package com.internshipradar.applications;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.internshipradar.auth.CurrentUser;
import com.internshipradar.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The application tracker (R12):
 *   GET   /api/applications        my applications
 *   POST  /api/applications        start tracking a posting {postingId, status?, appliedOn?, followUpOn?, notes?}
 *   DELETE /api/applications/{id}  stop tracking it
 *   PATCH /api/applications/{id}   change some fields; fields left out stay as they are, null clears a date
 * Someone else's application id answers 404, as if it didn't exist.
 */
@RestController
public class ApplicationController {

    static final int MAX_NOTES = 10_000;

    public record NewApplication(@NotNull Long postingId, String status, LocalDate appliedOn, LocalDate followUpOn,
                                 @Size(max = MAX_NOTES) String notes) {
    }

    private final ApplicationStore store;
    private final Clock clock;

    public ApplicationController(ApplicationStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @GetMapping("/api/applications")
    public List<Application> list(@AuthenticationPrincipal CurrentUser user) {
        return store.list(user.id());
    }

    @PostMapping("/api/applications")
    public ResponseEntity<Application> create(@AuthenticationPrincipal CurrentUser user,
                                              @Valid @RequestBody NewApplication body) {
        String status = body.status() == null ? "saved" : body.status();
        requireValidStatus(status);
        if (!store.postingExists(body.postingId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No such posting");
        }
        Instant now = clock.instant();
        long id = store.create(user.id(), body.postingId(), status, body.appliedOn(), body.followUpOn(),
                        body.notes() == null ? "" : body.notes(), ApplicationRules.respondedAt(status, null, now), now)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "You already track this posting"));
        return ResponseEntity.status(HttpStatus.CREATED).body(store.find(user.id(), id).orElseThrow());
    }

    /**
     * Takes the body as raw JSON so it can tell "field not sent" (keep it) from "field sent as null" (clear it),
     * which a normal Java record can't.
     */
    @PatchMapping("/api/applications/{id}")
    @Transactional
    public Application update(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
                              @RequestBody JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Expected a JSON object");
        }
        Application current = store.findForUpdate(user.id(), id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No such application"));

        String status = current.status();
        if (body.has("status")) {
            status = body.get("status").asText(null);
            requireValidStatus(status);
        }
        LocalDate appliedOn = body.has("appliedOn") ? date(body.get("appliedOn"), "appliedOn") : current.appliedOn();
        LocalDate followUpOn = body.has("followUpOn") ? date(body.get("followUpOn"), "followUpOn") : current.followUpOn();
        String notes = current.notes();
        if (body.has("notes")) {
            notes = body.get("notes").isNull() ? "" : body.get("notes").asText();
            if (notes.length() > MAX_NOTES) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "notes: at most " + MAX_NOTES + " characters");
            }
        }

        Instant now = clock.instant();
        store.update(user.id(), id, status, appliedOn, followUpOn, notes,
                ApplicationRules.respondedAt(status, current.respondedAt(), now), now);
        return store.find(user.id(), id).orElseThrow();
    }

    /** Stop tracking it: the posting goes back into the matches list (e.g. Undo after a mis-click). */
    @DeleteMapping("/api/applications/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        if (!store.delete(user.id(), id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No such application");
        }
        return ResponseEntity.noContent().build();
    }

    private static void requireValidStatus(String status) {
        if (status == null || !ApplicationRules.isValidStatus(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "status must be one of " + ApplicationRules.STATUSES);
        }
    }

    private static LocalDate date(JsonNode node, String field) {
        if (node.isNull()) {
            return null;
        }
        try {
            return LocalDate.parse(node.asText());
        } catch (DateTimeParseException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, field + ": expected a date like 2027-01-31");
        }
    }
}
