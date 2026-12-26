package director.app;

import org.springframework.http.HttpStatus;

/** A problem the player can understand and act on. */
public class ApiException extends RuntimeException {
    public final HttpStatus status;

    public ApiException(HttpStatus status, String message) { super(message); this.status = status; }

    public static ApiException notFound(String what) { return new ApiException(HttpStatus.NOT_FOUND, what + " was not found"); }

    public static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }

    public static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }
}
