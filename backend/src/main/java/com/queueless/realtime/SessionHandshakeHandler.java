package com.queueless.realtime;

import java.security.Principal;
import java.util.Map;

import com.queueless.shared.security.CurrentUser;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

/** The session cookie identifies the person. A connection without one can only be a waiting room screen. */
class SessionHandshakeHandler extends DefaultHandshakeHandler {

    /** Named after the user, which is how Spring finds the connections of one person. */
    record Listener(CurrentUser user) implements Principal {
        @Override
        public String getName() {
            return user.userId().toString();
        }
    }

    @Override
    protected Principal determineUser(ServerHttpRequest request, WebSocketHandler handler, Map<String, Object> attributes) {
        return request.getPrincipal() instanceof Authentication authentication
                && authentication.getPrincipal() instanceof CurrentUser user ? new Listener(user) : null;
    }
}
