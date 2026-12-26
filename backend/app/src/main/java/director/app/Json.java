package director.app;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import director.domain.Attr;
import director.domain.Attributes;
import director.match.Command;

import org.springframework.stereotype.Component;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.util.Map;

/** JSON for stored documents (tactics, team sheets, statistics). Web responses use Spring's own mapper. */
@Component
public class Json {
    private static final TypeReference<Map<Attr, Integer>> ATTRS = new TypeReference<>() {};
    private final JsonMapper mapper;

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
    @JsonSubTypes({@JsonSubTypes.Type(value = Command.ChangeTactic.class, name = "tactic"), @JsonSubTypes.Type(value = Command.Substitute.class, name = "sub")})
    private interface CommandMixin {}

    public Json() {
        SimpleModule m = new SimpleModule();
        m.addSerializer(Attributes.class, new ValueSerializer<>() {
            @Override public void serialize(Attributes v, JsonGenerator g, SerializationContext c) { g.writePOJO(v.asMap()); }
        });
        m.addDeserializer(Attributes.class, new ValueDeserializer<>() {
            @Override public Attributes deserialize(JsonParser p, DeserializationContext c) { return Attributes.of(p.readValueAs(ATTRS)); }
        });
        mapper = JsonMapper.builder().addModule(m).addMixIn(Command.class, CommandMixin.class).build();
    }

    /** Attributes change once a month but are read every day, and the objects are immutable. */
    private final Map<String, Attributes> attributes = new java.util.concurrent.ConcurrentHashMap<>();

    public Attributes attributes(String s) {
        if (attributes.size() > 30_000) attributes.clear();
        return attributes.computeIfAbsent(s, x -> mapper.readValue(x, Attributes.class));
    }

    public String write(Object o) { return mapper.writeValueAsString(o); }

    public <T> T read(String s, Class<T> type) { return mapper.readValue(s, type); }

    public <T> T read(String s, TypeReference<T> type) { return mapper.readValue(s, type); }
}
