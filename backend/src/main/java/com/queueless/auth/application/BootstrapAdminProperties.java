package com.queueless.auth.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("queueless.bootstrap-admin")
record BootstrapAdminProperties(String email, String password) {

    boolean isSet() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }

    @Override
    public String toString() {
        return "BootstrapAdminProperties[masked]";
    }
}
