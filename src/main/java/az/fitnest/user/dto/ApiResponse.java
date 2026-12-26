package az.fitnest.user.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Map;

/**
 * Success → bare {@code data}; error → {@code {"error":…}}. The apps read the fields at the root.
 * {@code @JsonValue} and not a databind serializer: Spring Boot 4 writes JSON with Jackson 3, which
 * ignores Jackson 2's {@code @JsonSerialize} and sent {@code {"data":…}}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
    T data,
    ApiError error
) {
    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(data, null);
    }

    public static <T> ApiResponse<T> error(ApiError apiError) {
        return new ApiResponse<>(null, apiError);
    }

    @JsonValue
    public Object asJson() {
        if (error != null) {
            return Map.of("error", error);
        }
        return data != null ? data : Map.of();
    }
}
