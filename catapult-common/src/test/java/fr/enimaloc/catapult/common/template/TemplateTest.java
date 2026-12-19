package fr.enimaloc.catapult.common.template;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateTest {

    /** GAME_NAME and HAS_GAME known, TITLE known but unreadable. */
    private static final TemplateValues VALUES = new TemplateValues() {
        @Override
        public String value(String name) {
            return switch (name) {
                case "GAME_NAME" -> "Doom";
                case "TITLE" -> throw new ValueUnavailableException(name);
                default -> null;
            };
        }

        @Override
        public Boolean condition(String name) {
            return "HAS_GAME".equals(name) ? Boolean.TRUE : null;
        }
    };

    @Test
    void unavailableValue_propagates() {
        assertThatThrownBy(() -> Template.parse("{{GAME}} {{TITLE}}", true).render(VALUES))
                .isInstanceOf(ValueUnavailableException.class)
                .hasMessageContaining("TITLE");
        assertThat(Template.parse("{{HAS_GAME ? [[{{GAME}}]] : [[{{TITLE}}]]}}", true).render(VALUES))
                .as("only the chosen branch is read").isEqualTo("Doom");
        assertThatThrownBy(() -> Template.parse("{{!HAS_GAME ? [[x]] : [[{{TITLE}}]]}}", true).render(VALUES))
                .isInstanceOf(ValueUnavailableException.class);
    }

    @Test
    void literalLength_countsLongestBranch_andIgnoresComparisons() {
        assertThat(Template.parse("ab{{A == 1 ? [[xyz]] : [[q]]}}", true).literalLength()).isEqualTo(5);
        assertThat(Template.parse("{{GAME}} avec {{GUEST_STARS}}", true).literalLength()).isEqualTo(6);
        assertThat(Template.parse("🎮 {{TITLE}}", true).literalLength()).isEqualTo(2);
        assertThat(Template.parse("{{{GAME}}}", true).literalLength()).isEqualTo(2);
        assertThat(Template.parse("{{HAS_GAME ? [[a]] : [[{{IS_MATURE ? [[bbb]] : [[]]}}]]}}", true).literalLength())
                .isEqualTo(3);
        String raw = "{{HAS_GAME ? [[a]]}}";
        assertThat(Template.parse(raw, true).literalLength()).as("malformed counts as typed").isEqualTo(raw.length());
        String off = "{{HAS_GAME ? [[a]] : [[b]]}}";
        assertThat(Template.parse(off, false).literalLength()).as("conditions off").isEqualTo(off.length());
        assertThat(Template.parse("\\{{x", true).literalLength()).as("an escape counts what it writes").isEqualTo(3);
    }

    @Test
    void parse_neverThrows_andNullIsEmpty() {
        for (String text : new String[]{null, "", "{{", "}}", "\\", "{{A ? [[", "{{A ? [[a]] : [[b]]", "{{(A ? [[a]] : [[b]]}}",
                "{{A == \"", "[[]]]]"}) {
            Template template = Template.parse(text, true);
            assertThat(template.nodes()).isNotNull();
            template.render(VALUES);
        }
        assertThat(Template.parse(null, true).render(VALUES)).isEmpty();
    }

    @Test
    void deepNesting_neverOverflows_andIsKeptRaw() {
        String parentheses = "{{" + "(".repeat(10_000) + "HAS_GAME ? [[a]] : [[b]]}}";
        assertThat(Template.parse(parentheses, true).render(VALUES)).isEqualTo(parentheses);
        String nots = "{{" + "!".repeat(10_000) + "HAS_GAME ? [[a]] : [[b]]}}";
        assertThat(Template.parse(nots, true).render(VALUES)).isEqualTo(nots);
        String terms = "{{" + "HAS_GAME && ".repeat(10_000) + "HAS_GAME ? [[a]] : [[b]]}}";
        assertThat(Template.parse(terms, true).render(VALUES)).isEqualTo(terms);

        String nested = "x";
        for (int i = 0; i < 10_000; i++) nested = "{{HAS_GAME ? [[" + nested + "]] : [[b]]}}";
        Template template = Template.parse(nested, true);
        String rendered = template.render(VALUES);
        assertThat(rendered).as("read down to the limit, the rest kept raw").startsWith("{{HAS_GAME ? [[{{HAS_GAME");
        assertThat(nested).contains(rendered);
        assertThat(template.literalLength()).isEqualTo(rendered.length());
    }

    /** A member's own 32 KB text, written to cost the most, reads in near-linear time (parse, render, check). */
    @Test
    void adversarialTexts_parseRenderAndCheck_inNearLinearTime() {
        Map<String, String> texts = new java.util.LinkedHashMap<>();
        texts.put("16k {{", "{{".repeat(16_384));
        texts.put("16k {{A ? [[", "{{A ? [[".repeat(4_096));
        texts.put("10k {{ then one }}", "{{".repeat(10_000) + "a".repeat(12_000) + "}}");
        texts.put("nested [[", "{{A ? [[ [[".repeat(2_978));
        texts.put("quotes", "{{A==\"".repeat(5_461));
        texts.put("brace runs", "{".repeat(16_000) + "?[[" + "}".repeat(16_000));
        texts.put("spaces", "{{ ".repeat(10_922));
        // warm up on a short text so the bound measures the algorithm, not the first JIT compile
        Template.check(Template.parse("{{A ? [[x]] : [[y]]}}", true).render(VALUES), TemplateCatalog.TITLE);
        texts.forEach((name, text) -> {
            long start = System.nanoTime();
            Template template = Template.parse(text, true);
            template.render(VALUES);
            Template.check(text, TemplateCatalog.TITLE);
            long millis = (System.nanoTime() - start) / 1_000_000;
            System.out.println("adversarial " + name + ": " + millis + " ms");
            assertThat(millis).as(name).isLessThan(500);
        });
    }

    @Test
    void nodes_carryTheirPositions() {
        Template template = Template.parse("Hi {{ GAME }} {{HAS_GAME ? [[a]] : [[b]]}}", true);

        assertThat(template.nodes()).hasSize(4);
        TemplateNode.Variable variable = (TemplateNode.Variable) template.nodes().get(1);
        assertThat(variable.name()).isEqualTo("GAME");
        assertThat(variable.start()).isEqualTo(3);
        assertThat(variable.length()).isEqualTo(10);
        TemplateNode.Conditional conditional = (TemplateNode.Conditional) template.nodes().get(3);
        assertThat(conditional.start()).isEqualTo(14);
        assertThat(conditional.length()).isEqualTo(28);
        assertThat(conditional.condition()).isEqualTo(new Condition.Has("GAME"));
        assertThat(conditional.whenTrue()).singleElement().isInstanceOf(TemplateNode.Text.class);
        assertThat(conditional.whenTrue().getFirst().start()).isEqualTo(29);
    }

    @Test
    void conditions_parseIntoTheirTree() {
        Template template = Template.parse("{{!A && HAS_B || C >= -1.5 && D == \"x\" && E != F ? [[a]] : [[b]]}}", true);

        Condition condition = ((TemplateNode.Conditional) template.nodes().getFirst()).condition();
        assertThat(condition).isEqualTo(new Condition.Or(
                new Condition.And(new Condition.Not(new Condition.Named("A")), new Condition.Has("B")),
                new Condition.And(
                        new Condition.And(
                                new Condition.Compare("C", Condition.Operator.GE, Condition.Operand.number("-1.5")),
                                new Condition.Compare("D", Condition.Operator.EQ, Condition.Operand.text("x"))),
                        new Condition.Compare("E", Condition.Operator.NE, Condition.Operand.variable("F")))));
    }

    @Test
    void mapValues_unknownNamesAreNull() {
        TemplateValues values = TemplateValues.of(Map.of("GAME_NAME", "Doom"), Map.of("HAS_GAME", false));
        assertThat(values.value("GAME_NAME")).isEqualTo("Doom");
        assertThat(values.value("NOPE")).isNull();
        assertThat(values.condition("HAS_GAME")).isFalse();
        assertThat(values.condition("NOPE")).isNull();
    }
}
