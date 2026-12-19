package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.service.MemberTemplateScopes;
import fr.enimaloc.catapult.service.http.ApiError;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * catapult-api's refusal of a text for its template language, as the mock answers it: a 400 {@code TEMPLATE_INVALID}
 * listing each problem as {@code {code, start, length, name, path}}. The mock's member has every experiment open.
 */
final class MockTemplates {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** The event messages' experiments in mock: every one open (the settings tell the same). */
    static final Set<String> EVERY_EXPERIMENT = Set.of(TemplateCatalog.DROPS_EXPERIMENT,
            TemplateCatalog.GUEST_STARS_EXPERIMENT);

    private MockTemplates() {
    }

    /** The most problems a refusal lists. */
    static final int MAX_LISTED = 50;

    /** The refusal listing {@code problems}; null when there are none. */
    static ApiError refusal(List<PathProblem> problems) {
        if (problems.isEmpty()) return null;
        List<Map<String, Object>> listed = new ArrayList<>();
        // as catapult-api's TemplateInvalidException: the first MAX_LISTED, then how many more
        for (PathProblem found : problems.subList(0, Math.min(problems.size(), MAX_LISTED))) {
            TemplateProblem p = found.problem();
            Map<String, Object> problem = new LinkedHashMap<>();
            problem.put("code", p.code().name());
            problem.put("start", p.start());
            problem.put("length", p.length());
            problem.put("name", p.name());
            problem.put("path", found.path());
            listed.add(problem);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", 400);
        body.put(ErrorCode.PROPERTY, ErrorCode.TEMPLATE_INVALID.code());
        body.put("detail", "Invalid template");
        body.put("problems", listed);
        if (problems.size() > MAX_LISTED) body.put("moreProblems", problems.size() - MAX_LISTED);
        return new ApiError(ErrorCode.TEMPLATE_INVALID, "Invalid template", JSON.valueToTree(body));
    }

    /** What the title language refuses in {@code title} (null: nothing to check); null when it takes it. */
    static ApiError title(String title) {
        return title == null ? null : single(title, TemplateCatalog.TITLE);
    }

    /**
     * What a Discord message subscribed to {@code events} ({@code *} for all) may not use, as catapult-api checks it:
     * the subscribed events' and every game event's variables; null when it takes it, or for no message.
     */
    static ApiError discord(String content, List<String> events, List<String> subscribable) {
        if (content == null || content.isBlank()) return null;
        List<TemplateScope> scopes = new ArrayList<>();
        scopes.add(MemberTemplateScopes.discordBase(subscribable, EVERY_EXPERIMENT));
        for (String event : events == null ? List.<String>of() : events) {
            if ("*".equals(event)) {
                scopes.add(MemberTemplateScopes.discordAll(EVERY_EXPERIMENT));
            } else if (subscribable.contains(event)) {
                scopes.add(MemberTemplateScopes.event(event, EVERY_EXPERIMENT));
            }
        }
        return single(content, TemplateScope.union(scopes.toArray(TemplateScope[]::new)));
    }

    private static ApiError single(String text, TemplateScope scope) {
        return refusal(Template.check(text, scope).stream().map(problem -> new PathProblem(null, problem)).toList());
    }
}
