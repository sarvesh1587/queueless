package com.queueless.shared.web;

import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OpenApiConfig {

    static {
        // The signed-in user comes from the session, so it is not a request parameter.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI().info(new Info().title("QueueLess API").version("v1")
                .description("Sessions use HttpOnly cookies. Requests that change data also need the X-XSRF-TOKEN header."));
    }
}
