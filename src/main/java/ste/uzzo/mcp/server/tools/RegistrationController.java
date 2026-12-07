package ste.uzzo.mcp.server.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registers an agent with a plain HTTP request, without the model (transport/US-000030): the
 * same four fields, validation, dialog and result as the tool {@code register_agent}, in the
 * MCP session named by the {@code Mcp-Session-Id} header. Errors are a JSON object with an
 * {@code error} message; no stack trace is returned.
 */
@RestController
class RegistrationController {

    static final String PATH = "/uzzo/register";

    private final AgentRegistration registration;
    private final SessionRegistry sessions;

    RegistrationController(AgentRegistration registration, SessionRegistry sessions) {
        this.registration = registration;
        this.sessions = sessions;
    }

    @PostMapping(PATH)
    ResponseEntity<Object> register(@RequestHeader(name = "Mcp-Session-Id", required = false) String sessionId,
            @RequestBody Map<String, Object> body) {
        if (sessionId == null || sessionId.isBlank()) {
            return error(HttpStatus.BAD_REQUEST, "The Mcp-Session-Id header is required");
        }
        if (!sessions.isActive(sessionId)) {
            return error(HttpStatus.NOT_FOUND, "Unknown or ended session");
        }
        List<String> grants = new ArrayList<>();
        Object requested = body.get("grants");
        if (requested instanceof List<?> list) {
            list.forEach(item -> grants.add(item == null ? null : item.toString()));
        } else if (requested != null) {
            return error(HttpStatus.BAD_REQUEST, "The grants must be a list of strings");
        }
        try {
            return ResponseEntity.ok(registration.register(sessionId,
                text(body, "name"), text(body, "id"), text(body, "basedir"), grants));
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Object> notReadable() {
        return error(HttpStatus.BAD_REQUEST, "The body must be a JSON object");
    }

    private static String text(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : value.toString();
    }

    private static ResponseEntity<Object> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
