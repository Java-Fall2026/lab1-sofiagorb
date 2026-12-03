package ua.restaurant.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import ua.restaurant.exception.UnsupportedMediaTypeException;
import ua.restaurant.exception.ValidationException;
import ua.restaurant.loader.LoadResult.FieldViolation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public final class JsonSupport {

    public static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";

    private static final ObjectMapper JSON_MAPPER = createJsonMapper();
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = VALIDATOR_FACTORY.getValidator();

    private JsonSupport() {
    }

    public static ObjectMapper createJsonMapper() {
        return configureMapper(new ObjectMapper());
    }

    public static ObjectMapper createYamlMapper() {
        YAMLFactory yamlFactory = YAMLFactory.builder()
                .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
                .build();
        return configureMapper(new ObjectMapper(yamlFactory));
    }

    public static ObjectMapper configureMapper(ObjectMapper mapper) {
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    public static <T> T readValid(HttpServletRequest req, Class<T> type) throws IOException {
        String contentType = req.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) {
            throw new UnsupportedMediaTypeException("Content-Type must be application/json");
        }

        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (body.isBlank()) {
            throw new IllegalArgumentException("Request body must not be empty");
        }

        T parsed;
        try {
            parsed = JSON_MAPPER.readValue(body, type);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Malformed JSON: " + e.getOriginalMessage(), e);
        }

        if (parsed == null) {
            throw new IllegalArgumentException("Request body must not be null");
        }

        Set<ConstraintViolation<T>> violations = VALIDATOR.validate(parsed);
        if (!violations.isEmpty()) {
            List<FieldViolation> details = violations.stream()
                    .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                    .map(v -> new FieldViolation(v.getPropertyPath().toString(), v.getMessage()))
                    .toList();
            throw new ValidationException("Validation failed", details);
        }

        return parsed;
    }

    public static void write(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType(JSON_CONTENT_TYPE);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        JSON_MAPPER.writeValue(resp.getOutputStream(), body);
    }
}