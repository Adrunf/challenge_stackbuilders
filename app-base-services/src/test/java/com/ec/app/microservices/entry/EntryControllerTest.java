package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice of {@link EntryController}: routes, filter per endpoint, JSON envelope and the values
 * passed to the (mocked) {@link IEntryService}. No database and no network.
 */
@WebMvcTest(controllers = EntryController.class)
class EntryControllerTest {

    private static final EntryVO FIRST = new EntryVO(1, "A title with more than five words", 120, 45);
    private static final EntryVO SECOND = new EntryVO(2, "Short one", 300, 7);

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private IEntryService entryService;

    @Test
    void allEntriesUsesNoFilter() throws Exception {
        when(entryService.getEntries(eq(EntryFilter.NO_FILTER), any(), any())).thenReturn(List.of(FIRST, SECOND));

        mockMvc.perform(get("/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("OK"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(2));

        verify(entryService, times(1)).getEntries(eq(EntryFilter.NO_FILTER), any(), any());
        verifyNoMoreInteractions(entryService);
    }

    @Test
    void longTitlesUsesMoreThanFiveWords() throws Exception {
        when(entryService.getEntries(eq(EntryFilter.MORE_THAN_FIVE_WORDS), any(), any())).thenReturn(List.of(FIRST));

        mockMvc.perform(get("/entries/long-titles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        verify(entryService, times(1)).getEntries(eq(EntryFilter.MORE_THAN_FIVE_WORDS), any(), any());
        verifyNoMoreInteractions(entryService);
    }

    @Test
    void shortTitlesUsesUpToFiveWords() throws Exception {
        when(entryService.getEntries(eq(EntryFilter.UP_TO_FIVE_WORDS), any(), any())).thenReturn(List.of(SECOND));

        mockMvc.perform(get("/entries/short-titles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        verify(entryService, times(1)).getEntries(eq(EntryFilter.UP_TO_FIVE_WORDS), any(), any());
        verifyNoMoreInteractions(entryService);
    }

    @Test
    void successBodyHasEnvelopeAndEntryFieldsInServiceOrder() throws Exception {
        when(entryService.getEntries(eq(EntryFilter.NO_FILTER), any(), any())).thenReturn(List.of(SECOND, FIRST));

        mockMvc.perform(get("/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("OK"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].rank").value(2))
                .andExpect(jsonPath("$.data[0].title").value("Short one"))
                .andExpect(jsonPath("$.data[0].points").value(300))
                .andExpect(jsonPath("$.data[0].comments").value(7))
                .andExpect(jsonPath("$.data[1].rank").value(1));
    }

    @Test
    void emptyListReturnsOkWithEmptyData() throws Exception {
        when(entryService.getEntries(eq(EntryFilter.UP_TO_FIVE_WORDS), any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/entries/short-titles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void passesRemoteAddressAndUserAgentToService() throws Exception {
        when(entryService.getEntries(any(), any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/entries")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.7");
                            return request;
                        })
                        .header("User-Agent", "JUnit/1.0"))
                .andExpect(status().isOk());

        verify(entryService).getEntries(EntryFilter.NO_FILTER, "203.0.113.7", "JUnit/1.0");
    }

    @Test
    void missingUserAgentIsPassedAsNull() throws Exception {
        when(entryService.getEntries(any(), any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/entries"))
                .andExpect(status().isOk());

        verify(entryService).getEntries(eq(EntryFilter.NO_FILTER), any(), isNull());
    }

    @Test
    void forwardedForHeaderDoesNotChangeClientIp() throws Exception {
        when(entryService.getEntries(any(), any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/entries")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.7");
                            return request;
                        })
                        .header("X-Forwarded-For", "10.9.9.9"))
                .andExpect(status().isOk());

        verify(entryService).getEntries(eq(EntryFilter.NO_FILTER), eq("203.0.113.7"), any());
    }
}
