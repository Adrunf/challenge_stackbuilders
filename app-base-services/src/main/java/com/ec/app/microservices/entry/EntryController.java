package com.ec.app.microservices.entry;

import com.ec.app.microservices.config.Response;
import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes the HN entries. Each endpoint maps to one {@link EntryFilter}; all the logic
 * (cache, filtering, usage log) lives in {@link IEntryService}.
 *
 * @author arobayo
 */
@RestController
@RequestMapping("/entries")
public class EntryController {

    private final IEntryService entryService;

    public EntryController(IEntryService entryService) {
        this.entryService = entryService;
    }

    /** All entries in page order. */
    @GetMapping
    public ResponseEntity<Response<List<EntryVO>>> all(HttpServletRequest request) {
        return respond(EntryFilter.NO_FILTER, request);
    }

    /** Titles with more than five words, most commented first. */
    @GetMapping("/long-titles")
    public ResponseEntity<Response<List<EntryVO>>> longTitles(HttpServletRequest request) {
        return respond(EntryFilter.MORE_THAN_FIVE_WORDS, request);
    }

    /** Titles with up to five words, most points first. */
    @GetMapping("/short-titles")
    public ResponseEntity<Response<List<EntryVO>>> shortTitles(HttpServletRequest request) {
        return respond(EntryFilter.UP_TO_FIVE_WORDS, request);
    }

    private ResponseEntity<Response<List<EntryVO>>> respond(EntryFilter filter, HttpServletRequest request) {
        List<EntryVO> entries = entryService.getEntries(
                filter, request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
        return ResponseEntity.ok(Response.<List<EntryVO>>builder()
                .data(entries)
                .message("OK")
                .code(200)
                .build());
    }
}
