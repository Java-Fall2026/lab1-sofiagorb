package ua.restaurant.web;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ua.restaurant.loader.LoadResult.FieldViolation;
import ua.restaurant.exception.UnsupportedMediaTypeException;
import ua.restaurant.exception.ValidationException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class JsonSupport {

    private final ObjectMapper mapper;
    private final Validator validator;

    public JsonSupport(ObjectMapper mapper, Validator validator) {
        this.mapper = Objects.requireNonNull(mapper, "ObjectMapper must not be null");
        this.validator = Objects.requireNonNull(validator, "Validator must not be null");
    }

    public static ObjectMapper createJsonMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    public static ObjectMapper createYamlMapper() {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    public <T> T readValid(HttpServletRequest req, Class<T> type) throws IOException {
        String contentType = req.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            throw new UnsupportedMediaTypeException("Очікується заголовок Content-Type: application/json");
        }

        T parsed;
        try {
            parsed = mapper.readValue(req.getInputStream(), type);
        } catch (JacksonException e) {
            throw new BadRequestException("Некоректний формат JSON у тілі запиту", e);
        }

        if (parsed == null) {
            throw new BadRequestException("Тіло запиту не може бути порожнім");
        }

        Set<ConstraintViolation<T>> violations = validator.validate(parsed);
        if (!violations.isEmpty()) {
            List<FieldViolation> errors = violations.stream()
                    .map(v -> {
                        String path = v.getPropertyPath().toString();
                        String field = path.isBlank() ? "object" : path;
                        return new FieldViolation(field, v.getMessage());
                    })
                    .sorted(Comparator.comparing(FieldViolation::field))
                    .toList();
            throw new ValidationException("Помилка валідації даних", errors);
        }

        return parsed;
    }

    public void write(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json; charset=UTF-8");
        mapper.writeValue(resp.getOutputStream(), body);
    }
}