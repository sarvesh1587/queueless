package com.queueless.notification.application;

import java.time.Duration;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Posts the fields To, From and Body with basic authentication, which is how Twilio's message API works. */
@Component
@ConditionalOnProperty(name = "queueless.sms.mode", havingValue = "http")
class HttpSmsSender implements SmsSender {

    private final RestClient client;
    private final SmsProperties properties;
    private final CircuitBreaker breaker;

    HttpSmsSender(SmsProperties properties, ProviderBreakers breakers) {
        // A refused number says nothing about the provider's health. Too many requests does.
        this.breaker = breakers.of("sms", ex -> !(ex instanceof HttpClientErrorException refused)
                || refused.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS));
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(5));
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(requests)
                .defaultHeaders(headers -> headers.setBasicAuth(properties.username(), properties.password())).build();
        this.properties = properties;
    }

    @Override
    public void send(String phone, String text) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", phone);
        form.add("From", properties.from());
        form.add("Body", text);
        breaker.executeRunnable(() -> client.post().uri(properties.url()).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().toBodilessEntity());
    }

    @Override
    public boolean delivers() {
        return true;
    }
}
