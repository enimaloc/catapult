package fr.enimaloc.catapult.common.dto;


import fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto;
import fr.enimaloc.catapult.common.event.ChannelEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every record in this package (and its sub-packages), and every {@link ChannelEvents} payload, crosses the api/web
 * boundary as JSON. Builds one fully populated
 * instance of each through its canonical constructor and checks that Jackson 3 (what both
 * modules use) writes it and reads back an equal value — catching records that can't be
 * deserialized, or whose JSON shape silently loses a field.
 */
class DtoJsonContractTest {

    private final ObjectMapper json = JsonMapper.builder().build();

    static Stream<Class<?>> records() throws IOException, URISyntaxException {
        List<Class<?>> dtos = recordsBeside(AppConfigResponse.class);
        assertThat(dtos).as("records found beside %s", AppConfigResponse.class.getName()).hasSizeGreaterThan(100);
        List<Class<?>> events = recordsBeside(ChannelEvents.class);
        assertThat(events).as("records found beside %s", ChannelEvents.class.getName()).isNotEmpty();
        return Stream.concat(dtos.stream(), events.stream());
    }

    /** The records in {@code anchor}'s package and its sub-packages, sorted by name. */
    private static List<Class<?>> recordsBeside(Class<?> anchor) throws IOException, URISyntaxException {
        URL root = anchor.getResource(anchor.getSimpleName() + ".class");
        Path dir = Path.of(root.toURI()).getParent();
        List<Class<?>> records = new ArrayList<>();
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String relative = dir.relativize(file).toString();
                if (!relative.endsWith(".class")) continue;
                String simpleName = relative.substring(0, relative.length() - ".class".length())
                    .replace(file.getFileSystem().getSeparator(), ".");
                Class<?> type = load(anchor.getPackageName() + "." + simpleName);
                if (type.isRecord()) records.add(type);
            }
        }
        records.sort(Comparator.comparing(Class::getName));
        return records;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("records")
    void roundTripsThroughJson(Class<?> type) {
        Object instance = sample(type);

        String written = json.writeValueAsString(instance);
        Object read = json.readValue(written, type);

        assertThat(read).usingRecursiveComparison().isEqualTo(instance);
    }

    @Test
    void scheduleDtoWritesLocalAndInstantTimesAsIso() {
        var dto = new CustomBindingScheduleDto(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                LocalDateTime.parse("2026-11-10T20:00:00"), LocalDateTime.parse("2026-11-10T22:00:00"), "NONE",
                List.of(), null, "Europe/Paris", false, false, Instant.parse("2026-11-10T19:00:00Z"));

        String written = json.writeValueAsString(dto);

        assertThat(written).contains("\"startsAt\":\"2026-11-10T20:00:00\"")
                .contains("\"nextStart\":\"2026-11-10T19:00:00Z\"");
    }

    @Test
    void scheduleFieldsOfTheStateAreOmittedWhenEmpty() {
        String written = json.writeValueAsString(new CustomBindingsStateDto(true, List.of(), null, null));

        assertThat(written).doesNotContain("schedules").doesNotContain("canRepeat").doesNotContain("premiumUi");
    }

    @Test
    void premiumUiOfTheStateIsWrittenWhenKnown() {
        String written = json.writeValueAsString(new CustomBindingsStateDto(true, List.of(), null, null, null,
                Map.of(), Map.of(), false, true));

        assertThat(written).contains("\"premiumUi\":true").contains("\"canRepeat\":false");
    }

    @Test
    void adminMemberReadsAsOutOfDryRunWhenAnOlderApiLeavesTheFlagOut() {
        var member = json.readValue("{\"id\":\"" + java.util.UUID.randomUUID() + "\",\"systemAccount\":false,\"botEnabled\":true}",
                fr.enimaloc.catapult.common.dto.admin.AdminMemberDto.class);
        var inDryRun = new fr.enimaloc.catapult.common.dto.admin.AdminMemberDto(member.id(), null, null, null, null,
                false, true, "ACTIVE", null, null, false, null, true);

        assertThat(member.dryRun()).isFalse();
        assertThat(json.readValue(json.writeValueAsString(inDryRun),
                fr.enimaloc.catapult.common.dto.admin.AdminMemberDto.class).dryRun()).isTrue();
    }

    @Test
    void memberSummaryReadsAsOutOfDryRunWhenAnOlderApiLeavesTheFlagOut() {
        var summary = json.readValue("{\"id\":\"" + java.util.UUID.randomUUID() + "\",\"twitchUsername\":\"a\"}",
                fr.enimaloc.catapult.common.dto.admin.AdminMemberSummaryDto.class);

        assertThat(summary.dryRun()).isFalse();
        assertThat(json.writeValueAsString(new fr.enimaloc.catapult.common.dto.admin.AdminMemberSummaryDto(
                summary.id(), "a", true))).contains("\"dryRun\":true");
    }

    // --- sample values ------------------------------------------------------------------------

    private static Object sample(Type type) {
        return sample(type, Map.of());
    }

    /**
     * {@code bindings}: the type arguments of the record being sampled, so that a parameterized
     * record component ({@code AdminPage<ExperimentAssignmentDto> page}) gets its {@code T} sampled as
     * the argument, not as its bound.
     */
    private static Object sample(Type type, Map<TypeVariable<?>, Type> bindings) {
        if (type instanceof ParameterizedType parameterized) {
            Class<?> raw = (Class<?>) parameterized.getRawType();
            Type[] args = parameterized.getActualTypeArguments();
            if (List.class.isAssignableFrom(raw)) return List.of(sample(args[0], bindings));
            if (Set.class.isAssignableFrom(raw)) return Set.of(sample(args[0], bindings));
            if (Map.class.isAssignableFrom(raw)) return Map.of(sample(args[0], bindings), sample(args[1], bindings));
            if (raw.isRecord()) {
                TypeVariable<?>[] params = raw.getTypeParameters();
                Map<TypeVariable<?>, Type> bound = new HashMap<>();
                for (int i = 0; i < params.length; i++) bound.put(params[i], resolve(args[i], bindings));
                return sampleRecord(raw, bound);
            }
            return sample(raw, bindings);
        }
        if (type instanceof TypeVariable<?> variable) {
            Type argument = bindings.get(variable);
            return sample(argument != null ? argument : variable.getBounds()[0], bindings);
        }
        Class<?> cls = (Class<?>) type;
        if (cls == String.class) return "value";
        if (cls == int.class || cls == Integer.class) return 7;
        if (cls == long.class || cls == Long.class) return 7L;
        if (cls == double.class || cls == Double.class) return 0.5;
        if (cls == java.math.BigDecimal.class) return new java.math.BigDecimal("1.5");
        if (cls == float.class || cls == Float.class) return 0.5f;
        if (cls == boolean.class || cls == Boolean.class) return true;
        if (cls == Instant.class) return Instant.parse("2026-01-02T03:04:05Z");
        if (cls == LocalDate.class) return LocalDate.parse("2026-01-02");
        if (cls == LocalDateTime.class) return LocalDateTime.parse("2026-11-10T20:00:00");
        if (cls == UUID.class) return UUID.fromString("00000000-0000-0000-0000-000000000001");
        if (cls == Object.class) return "value";
        if (cls.isEnum()) return cls.getEnumConstants()[0];
        if (cls.isArray()) {
            Object array = Array.newInstance(cls.getComponentType(), 1);
            Array.set(array, 0, sample(cls.getComponentType(), bindings));
            return array;
        }
        if (List.class.isAssignableFrom(cls)) return Collections.emptyList();
        if (Map.class.isAssignableFrom(cls)) return Collections.emptyMap();
        if (cls.isRecord()) return sampleRecord(cls, Map.of());
        if (cls.isSealed()) return sample(cls.getPermittedSubclasses()[0], bindings);
        throw new IllegalArgumentException("No sample value for " + cls.getName() + " — add one to DtoJsonContractTest");
    }

    /** {@code type} with the enclosing record's type variables replaced by their arguments. */
    private static Type resolve(Type type, Map<TypeVariable<?>, Type> bindings) {
        return type instanceof TypeVariable<?> variable && bindings.containsKey(variable) ? bindings.get(variable) : type;
    }

    private static Object sample(Class<?> record) {
        return sampleRecord(record, Map.of());
    }

    private static Object sampleRecord(Class<?> record, Map<TypeVariable<?>, Type> bindings) {
        if (!record.isRecord()) return sample(record, bindings);
        RecordComponent[] components = record.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = sample(components[i].getGenericType(), bindings);
        }
        try {
            var constructor = record.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot build a " + record.getName(), e);
        }
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
