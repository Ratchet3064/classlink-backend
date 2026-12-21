package me.asell.classlink.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * The JSON body of every error response, e.g.
 * { "status": 400, "message": "Please fix the highlighted fields", "fieldErrors": { "email": "must be a well-formed email address" } }
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(int status, String message, Map<String, String> fieldErrors) {

    public ApiError(int status, String message) {
        this(status, message, null);
    }
}
