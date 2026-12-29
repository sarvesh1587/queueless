package com.queueless.auth.application;

public record IssuedTokens(String accessToken, String refreshToken) {

    @Override
    public String toString() {
        return "IssuedTokens[masked]";
    }
}
