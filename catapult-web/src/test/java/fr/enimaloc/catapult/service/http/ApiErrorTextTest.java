package fr.enimaloc.catapult.service.http;

import static org.assertj.core.api.Assertions.assertThat;

import fr.enimaloc.catapult.common.error.ErrorCode;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

class ApiErrorTextTest {

    private final StaticMessageSource messages = new StaticMessageSource();
    private final ApiErrorText text = new ApiErrorText(messages);

    ApiErrorTextTest() {
        messages.addMessage("api.error.twitchat_widget_disabled", Locale.ENGLISH, "Disabled for {0}");
    }

    @Test
    void knownKey_isTheTextWithItsArguments() {
        ApiError error = new ApiError(ErrorCode.TWITCHAT_WIDGET_DISABLED, null, null);

        assertThat(text.text(error, Locale.ENGLISH, "streamer")).contains("Disabled for streamer");
    }

    @Test
    void codeWithoutAMessage_isEmpty() {
        assertThat(text.text(new ApiError(ErrorCode.CONFLICT, null, null), Locale.ENGLISH)).isEmpty();
    }

    @Test
    void sourceFallingBackToTheKey_isEmpty() {
        StaticMessageSource fallback = new StaticMessageSource();
        fallback.setUseCodeAsDefaultMessage(true);

        assertThat(new ApiErrorText(fallback).text(new ApiError(ErrorCode.CONFLICT, null, null), Locale.ENGLISH))
                .isEmpty();
    }

    private static ApiError templateInvalid(String problems) {
        return new ApiError(ErrorCode.TEMPLATE_INVALID, "Invalid template", tools.jackson.databind.json.JsonMapper
                .builder().build().readTree("{\"code\":\"template_invalid\",\"problems\":" + problems + "}"));
    }

    @Test
    void templateInvalid_isEachProblem_withItsNameAndPositionFromOne() {
        messages.addMessage("template.problem.UNKNOWN_VARIABLE", Locale.ENGLISH, "Unknown variable {0} (position {1})");
        messages.addMessage("template.problem.UNCLOSED", Locale.ENGLISH, "Never closed (position {1})");
        ApiError error = templateInvalid("[{\"code\":\"UNKNOWN_VARIABLE\",\"start\":0,\"length\":8,\"name\":\"NOPE\","
                + "\"path\":null},{\"code\":\"UNCLOSED\",\"start\":1233,\"length\":2,\"name\":null,"
                + "\"path\":\"$[1].message\"},{\"code\":\"FUTURE_CODE\",\"start\":4,\"name\":\"X\"},"
                + "{\"code\":\"FUTURE_CODE\"},{\"start\":3}]");

        assertThat(text.templateProblems(error, Locale.ENGLISH)).containsExactly(
                new ApiErrorText.TemplateProblemText(null, "Unknown variable NOPE (position 1)"),
                new ApiErrorText.TemplateProblemText("$[1].message", "Never closed (position 1234)"),
                new ApiErrorText.TemplateProblemText(null, "FUTURE_CODE X (5)"),
                new ApiErrorText.TemplateProblemText(null, "FUTURE_CODE (1)"));
        assertThat(text.templateLines(error, Locale.ENGLISH)).element(1)
                .isEqualTo("$[1].message: Never closed (position 1234)");
        assertThat(text.text(error, Locale.ENGLISH)).contains("Unknown variable NOPE (position 1)\n"
                + "$[1].message: Never closed (position 1234)\nFUTURE_CODE X (5)\nFUTURE_CODE (1)");
    }

    @Test
    void templateInvalid_listingOnlySomeProblems_endsWithHowManyMore() {
        messages.addMessage("template.problem.UNCLOSED", Locale.ENGLISH, "Never closed (position {1})");
        messages.addMessage(ApiErrorText.TEMPLATE_PROBLEMS_MORE, Locale.ENGLISH, "+{0} more");
        ApiError error = new ApiError(ErrorCode.TEMPLATE_INVALID, "Invalid template", tools.jackson.databind.json
                .JsonMapper.builder().build().readTree("{\"code\":\"template_invalid\",\"problems\":[{\"code\":"
                        + "\"UNCLOSED\",\"start\":0}],\"moreProblems\":12}"));

        assertThat(text.templateProblems(error, Locale.ENGLISH)).containsExactly(
                new ApiErrorText.TemplateProblemText(null, "Never closed (position 1)"),
                new ApiErrorText.TemplateProblemText(null, "+12 more"));
        assertThat(text.templateLines(templateInvalid("[{\"code\":\"UNCLOSED\",\"start\":0}]"), Locale.ENGLISH))
                .containsExactly("Never closed (position 1)");
    }

    @Test
    void templateInvalid_listingNothing_isItsCodesMessage_andOtherErrorsListNoProblem() {
        messages.addMessage("api.error.template_invalid", Locale.ENGLISH, "Invalid template");

        assertThat(text.text(templateInvalid("[]"), Locale.ENGLISH)).contains("Invalid template");
        assertThat(text.templateProblems(templateInvalid("{}"), Locale.ENGLISH)).isEmpty();
        assertThat(text.templateProblems(new ApiError(ErrorCode.TEMPLATE_INVALID, null, null), Locale.ENGLISH))
                .isEmpty();
        assertThat(text.templateProblems(new ApiError(ErrorCode.CONFLICT, null, null), Locale.ENGLISH)).isEmpty();
        assertThat(text.templateProblems(null, Locale.ENGLISH)).isEmpty();
    }

    @Test
    void unknownCode_orNoError_isEmpty() {
        assertThat(text.text(new ApiError(null, null, null), Locale.ENGLISH)).isEmpty();
        assertThat(text.text(null, Locale.ENGLISH)).isEmpty();
    }
}
