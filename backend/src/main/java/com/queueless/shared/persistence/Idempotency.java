package com.queueless.shared.persistence;

import java.util.function.Supplier;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.Sha256;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes a request safe to repeat after a timeout. The key is saved in the same transaction as the work, so there is
 * never a key without a result. A copy that arrives while the first is running waits for it on the primary key,
 * and then gets its answer. A failed request leaves no key behind and can be tried again.
 */
@Component
public class Idempotency {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final TransactionTemplate transaction;

    Idempotency(JdbcClient jdbc, JsonMapper json, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.json = json;
        this.transaction = transaction;
    }

    /** {@code request} is everything that identifies the operation: its name, target and body. */
    public <T> T once(CurrentUser user, String key, Object request, Class<T> type, Supplier<T> work) {
        if (user.organizationId() == null) {
            // Every such operation belongs to a hospital, and this person has none active.
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        if (key.length() < 8 || key.length() > 100) {
            throw new BusinessException(ErrorCode.REQUEST_FAILED, "The Idempotency-Key must have 8 to 100 characters.");
        }
        String hash = Sha256.hex(json.writeValueAsString(request));
        return transaction.execute(status -> {
            boolean first = jdbc.sql("""
                    INSERT INTO idempotency_key (organization_id, user_id, key, request_hash)
                    VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                    """).params(user.organizationId(), user.userId(), key, hash).update() == 1;
            if (!first) {
                return replay(user, key, hash, type);
            }
            T result = work.get();
            jdbc.sql("UPDATE idempotency_key SET response = ? WHERE organization_id = ? AND user_id = ? AND key = ?")
                    .params(json.writeValueAsString(result), user.organizationId(), user.userId(), key).update();
            return result;
        });
    }

    private <T> T replay(CurrentUser user, String key, String hash, Class<T> type) {
        record Stored(String requestHash, String response) {
        }
        Stored stored = jdbc.sql("""
                SELECT request_hash, response FROM idempotency_key
                WHERE organization_id = ? AND user_id = ? AND key = ?
                """).params(user.organizationId(), user.userId(), key).query(Stored.class).single();
        if (!stored.requestHash().equals(hash)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return json.readValue(stored.response(), type);
    }
}
