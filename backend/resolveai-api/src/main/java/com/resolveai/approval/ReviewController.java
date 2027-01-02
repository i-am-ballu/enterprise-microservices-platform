package com.resolveai.approval;

import com.resolveai.incident.detection.InvoiceReferral;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;

@RestController
@ConditionalOnProperty(name = "resolveai.approval.enabled", havingValue = "true")
@RequestMapping(path = "/api/invoice-reviews", produces = "application/json")
public class ReviewController {
    private final InvoiceReviews reviews;
    private final InvoiceReferral.Requests requests;

    public ReviewController(InvoiceReviews reviews, InvoiceReferral.Requests requests) {
        this.reviews = reviews;
        this.requests = requests;
    }

    static long id(String raw) {
        if (!raw.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
        return Long.parseLong(raw);
    }

    private static void validate(boolean valid) {
        if (!valid) throw new IllegalArgumentException();
    }

    @GetMapping
    InvoiceReviews.Page list(@RequestParam MultiValueMap<String,String> params) {
        validate(params.isEmpty() || params.size() == 1 && params.containsKey("after") && params.get("after").size() == 1);
        return reviews.list(params.isEmpty() ? 0 : id(params.getFirst("after")));
    }

    @GetMapping("/{id}")
    InvoiceReviews.Detail detail(@PathVariable String id, @RequestParam MultiValueMap<String,String> params) {
        validate(params.isEmpty());
        return reviews.detail(id(id));
    }

    @PostMapping(path = "/requests/{incident}", consumes = "application/json")
    InvoiceReviews.Summary request(@PathVariable String incident, @RequestBody Map<String,Object> body,
                                   @RequestParam MultiValueMap<String,String> params) {
        validate(params.isEmpty() && body.equals(Map.of("action", "REQUEST_FINANCE_REVIEW")));
        return requests.create(id(incident));
    }

    @PostMapping(path = "/{id}/decisions", consumes = "application/json")
    InvoiceReviews.Summary decide(@PathVariable String id, @RequestBody Map<String,Object> body,
                                  @RequestParam MultiValueMap<String,String> params) {
        validate(params.isEmpty() && body.keySet().equals(Set.of("decision","reason","evidenceVersion"))
                && body.values().stream().allMatch(String.class::isInstance));
        return reviews.decide(id(id), new ReviewPolicy.Command(ReviewPolicy.Decision.valueOf((String)body.get("decision")),
                (String)body.get("reason"), (String)body.get("evidenceVersion")));
    }

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid() { return error(400, "INVALID_REQUEST"); }
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<?> denied() { return error(403, "FORBIDDEN"); }
    @ExceptionHandler(ReviewPolicy.Hidden.class)
    ResponseEntity<?> hidden() { return error(404, "REVIEW_NOT_FOUND"); }
    @ExceptionHandler({ReviewPolicy.Conflict.class, InvoiceReconciliation.UnsupportedInvoice.class})
    ResponseEntity<?> conflict() { return error(409, "REVIEW_CONFLICT"); }
    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<?> unavailable() { return error(500, "REVIEW_UNAVAILABLE"); }

    private ResponseEntity<?> error(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
