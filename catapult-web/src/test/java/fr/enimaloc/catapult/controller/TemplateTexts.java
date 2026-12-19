package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.StaticMessageSource;
import tools.jackson.databind.json.JsonMapper;

import java.util.Locale;

/** The texts of a refused template for the controllers' tests, and catapult-api's refusal of one. */
@TestConfiguration
public class TemplateTexts {

    @Bean
    StaticMessageSource messageSource() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("template.problem.UNKNOWN_VARIABLE", Locale.ENGLISH, "Unknown variable {0} (position {1})");
        messages.addMessage("template.problem.UNKNOWN_VARIABLE", Locale.FRENCH, "Variable inconnue {0} (position {1})");
        return messages;
    }

    @Bean
    ApiErrorText apiErrorText(StaticMessageSource messageSource) {
        return new ApiErrorText(messageSource);
    }

    /** catapult-api's 400 TEMPLATE_INVALID for {@code {{NOPE}}} at the start of a text. */
    public static ApiError unknownNope() {
        return new ApiError(ErrorCode.TEMPLATE_INVALID, "Invalid template", JsonMapper.builder().build().readTree(
                "{\"status\":400,\"code\":\"template_invalid\",\"problems\":[{\"code\":\"UNKNOWN_VARIABLE\","
                        + "\"start\":0,\"length\":8,\"name\":\"NOPE\",\"path\":null}]}"));
    }
}
