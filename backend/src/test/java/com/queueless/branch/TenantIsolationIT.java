package com.queueless.branch;

import java.util.List;
import java.util.UUID;

import com.queueless.branch.domain.Branch;
import com.queueless.branch.persistence.BranchRepository;
import com.queueless.shared.tenancy.TenantContext;
import com.queueless.support.Browser;
import com.queueless.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Each isolation layer is tested by itself, so that one of them failing cannot hide behind another. */
class TenantIsolationIT extends IntegrationTest {

    @Autowired
    private BranchRepository branches;
    @Autowired
    private TransactionTemplate transaction;

    private UUID hospitalA;
    private UUID hospitalB;
    private UUID branchA;
    private UUID branchB;

    @BeforeEach
    void twoHospitals() {
        hospitalA = createOrganization("Hospital A");
        hospitalB = createOrganization("Hospital B");
        branchA = createBranch(hospitalA, "A1");
        branchB = createBranch(hospitalB, "B1");
    }

    private Browser adminOf(UUID organization) throws Exception {
        String email = uniqueEmail();
        assignRole(createUser(email), "HOSPITAL_ADMIN", organization, null);
        return signedInAs(email);
    }

    @Test
    void apiShowsOnlyTheOwnHospital() throws Exception {
        Browser admin = adminOf(hospitalA);
        assertThat(admin.get("/api/v1/branches").expectStatus(200).<List<String>>json("$[*].id"))
                .containsExactly(branchA.toString());
        admin.get("/api/v1/branches/" + branchA).expectStatus(200);
    }

    @Test
    void anotherHospitalsRecordLooksExactlyLikeAMissingOne() throws Exception {
        Browser admin = adminOf(hospitalA);
        var foreign = admin.get("/api/v1/branches/" + branchB).expectProblem(404, "NOT_FOUND");
        var missing = admin.get("/api/v1/branches/" + UUID.randomUUID()).expectProblem(404, "NOT_FOUND");
        assertThat(foreign.<String>json("$.detail")).isEqualTo(missing.<String>json("$.detail"));
    }

    @Test
    void branchManagerSeesOnlyTheirBranch() throws Exception {
        UUID otherBranch = createBranch(hospitalA, "A2");
        String email = uniqueEmail();
        assignRole(createUser(email), "BRANCH_MANAGER", hospitalA, branchA);
        Browser manager = signedInAs(email);
        assertThat(manager.get("/api/v1/branches").<List<String>>json("$[*].code")).containsExactly("A1");
        manager.get("/api/v1/branches/" + otherBranch).expectProblem(404, "NOT_FOUND");
    }

    @Test
    void hibernateFiltersEntityQueries() {
        List<Branch> seenByA = TenantContext.callAs(hospitalA, branches::findAll);
        assertThat(seenByA).singleElement()
                .satisfies(branch -> assertThat(branch.getId()).isEqualTo(branchA));
        assertThat(TenantContext.callAs(hospitalA, () -> branches.findInTenant(branchB))).isEmpty();
        assertThat(branches.findAll()).isEmpty();
    }

    @Test
    void postgresFiltersNativeSql() {
        assertThat(TenantContext.callAs(hospitalA, this::visibleBranchIds)).containsExactly(branchA);
        assertThat(TenantContext.callAs(hospitalB, this::visibleBranchIds)).containsExactly(branchB);
    }

    @Test
    void nothingIsVisibleWithoutATenantAndTheSettingDoesNotLeakThroughThePool() {
        for (int i = 0; i < 20; i++) {
            TenantContext.callAs(hospitalA, this::visibleBranchIds);
            assertThat(visibleBranchIds()).isEmpty();
            assertThat(appDb.sql("SELECT id FROM branch").query(UUID.class).list()).isEmpty();
        }
    }

    @Test
    void postgresRefusesWritesForAnotherHospital() {
        assertThatThrownBy(() -> TenantContext.callAs(hospitalA, () -> transaction.execute(status -> appDb
                .sql("INSERT INTO branch (organization_id, name, code) VALUES (?, 'Planted', 'X1')")
                .param(hospitalB).update())))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("row-level security");
        int changed = TenantContext.callAs(hospitalA, () -> transaction.execute(status -> appDb
                .sql("UPDATE branch SET name = 'Hijacked' WHERE id = ?").param(branchB).update()));
        assertThat(changed).isZero();
    }

    @Test
    void foreignKeysRefuseAnotherHospitalsBranch() {
        UUID user = createUser(uniqueEmail());
        assertThatThrownBy(() -> assignRole(user, "RECEPTIONIST", hospitalA, branchB))
                .hasMessageContaining("role_assignment_branch_same_tenant");
    }

    @Test
    void tenantCannotChangeInsideATransaction() {
        assertThatThrownBy(() -> TenantContext.callAs(hospitalA, () -> transaction.execute(status ->
                TenantContext.callAs(hospitalB, branches::count))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void auditEntriesBelongToTheHospitalAndCannotBeChanged() throws Exception {
        adminOf(hospitalA);
        List<String> seenByA = TenantContext.callAs(hospitalA, () -> transaction.execute(status ->
                appDb.sql("SELECT action FROM audit_log").query(String.class).list()));
        assertThat(seenByA).containsExactly("SIGNED_IN");
        List<String> seenByB = TenantContext.callAs(hospitalB, () -> transaction.execute(status ->
                appDb.sql("SELECT action FROM audit_log").query(String.class).list()));
        assertThat(seenByB).isEmpty();
        assertThatThrownBy(() -> appDb.sql("UPDATE audit_log SET action = 'X'").update())
                .hasMessageContaining("permission denied");
        assertThatThrownBy(() -> appDb.sql("DELETE FROM audit_log").update())
                .hasMessageContaining("permission denied");
    }

    private List<UUID> visibleBranchIds() {
        return transaction.execute(status -> appDb.sql("SELECT id FROM branch").query(UUID.class).list());
    }
}
