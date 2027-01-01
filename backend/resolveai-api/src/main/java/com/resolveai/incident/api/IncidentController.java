package com.resolveai.incident.api;

import com.resolveai.incident.detection.IncidentQueries;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

import static com.resolveai.incident.detection.IncidentViews.*;

@RestController
@RequestMapping(path = "/api/incidents", produces = "application/json")
public class IncidentController {
    private final IncidentQueries queries;

    public IncidentController(IncidentQueries queries) {
        this.queries = queries;
    }

    static final class InvalidInput extends RuntimeException {}

    private static long number(String raw, long min, long max) {
        if (!raw.matches("0|[1-9][0-9]{0,18}")) throw new InvalidInput();
        try {
            long value = Long.parseLong(raw);
            if (value < min || value > max) throw new InvalidInput();
            return value;
        } catch (NumberFormatException overflow) {
            throw new InvalidInput();
        }
    }

    @GetMapping
    Page list(@RequestParam MultiValueMap<String, String> params) {
        if (!Set.of("page", "size").containsAll(params.keySet())
                || params.values().stream().anyMatch(values -> values.size() != 1)) throw new InvalidInput();
        int page = params.containsKey("page") ? (int) number(params.getFirst("page"), 0, 10000) : 0;
        int size = params.containsKey("size") ? (int) number(params.getFirst("size"), 1, 100) : 20;
        return queries.list(page, size);
    }

    private long key(String id, MultiValueMap<String, String> params) {
        if (!params.isEmpty()) throw new InvalidInput();
        return number(id, 1, Long.MAX_VALUE);
    }

    @GetMapping("/{id}")
    Detail detail(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.detail(key(id, params));
    }

    @GetMapping("/{id}/evidence")
    Evidence evidence(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.evidence(key(id, params));
    }

    @GetMapping("/{id}/discrepancy")
    Discrepancy discrepancy(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.discrepancy(key(id, params));
    }

    @GetMapping("/{id}/impact")
    Impact impact(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.impact(key(id, params));
    }

    @GetMapping("/{id}/investigation")
    Findings investigation(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.investigation(key(id, params));
    }

    @GetMapping("/{id}/audit")
    Timeline audit(@PathVariable String id, @RequestParam MultiValueMap<String, String> params) {
        return queries.audit(key(id, params));
    }
}
