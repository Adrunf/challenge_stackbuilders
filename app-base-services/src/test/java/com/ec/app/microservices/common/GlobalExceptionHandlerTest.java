package com.ec.app.microservices.common;

import com.ec.app.microservices.entry.EntryController;
import com.ec.app.microservices.entry.IEntryService;
import com.ec.app.microservices.entry.SourceUnavailableException;
import com.ec.app.microservices.entry.UnexpectedContentException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link GlobalExceptionHandler} through the real web slice: the mocked {@link IEntryService} throws and the
 * response must be the {@code Response<Void>} envelope with the right status and no internal details.
 */
@WebMvcTest(controllers = EntryController.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private IEntryService entryService;

    @Test
    void sourceUnavailableIsBadGateway() throws Exception {
        when(entryService.getEntries(any(), any(), any()))
                .thenThrow(new SourceUnavailableException("HN timed out", new RuntimeException("boom")));

        mockMvc.perform(get("/entries"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(502))
                .andExpect(jsonPath("$.message").value("Source unavailable"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void unexpectedContentIsBadGateway() throws Exception {
        when(entryService.getEntries(any(), any(), any()))
                .thenThrow(new UnexpectedContentException("no entries parsed"));

        mockMvc.perform(get("/entries/long-titles"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(502))
                .andExpect(jsonPath("$.message").value("Source returned unexpected content"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void unexpectedExceptionIsInternalServerErrorWithoutLeakingDetails() throws Exception {
        when(entryService.getEntries(any(), any(), any()))
                .thenThrow(new IllegalStateException("secret detail"));

        String body = mockMvc.perform(get("/entries/short-titles"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("Generic error"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("secret detail", "IllegalStateException", "at com.ec");
    }

    @Test
    void wrongMethodIsMethodNotAllowedWithEnvelope() throws Exception {
        mockMvc.perform(post("/entries"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(405))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void unknownPathIsNotFoundWithEnvelope() throws Exception {
        mockMvc.perform(get("/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void errorBodyHasNoLegacyMapFields() throws Exception {
        when(entryService.getEntries(any(), any(), any()))
                .thenThrow(new SourceUnavailableException("down", new RuntimeException()));

        mockMvc.perform(get("/entries"))
                .andExpect(jsonPath("$.timestamp").doesNotExist())
                .andExpect(jsonPath("$.path").doesNotExist())
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(jsonPath("$.status").doesNotExist());
    }
}
