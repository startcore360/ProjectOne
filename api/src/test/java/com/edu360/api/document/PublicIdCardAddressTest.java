package com.edu360.api.document;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.edu360.api.document.controller.PublicVerificationController;
import com.edu360.api.document.service.CertificateService;
import com.edu360.api.document.service.IdCardService;

/** The address printed on older cards: a browser gets the page for people, the app gets data. */
class PublicIdCardAddressTest {
    private static final String TOKEN = "Ab3_-".repeat(8) + "xyz";
    private final IdCardService cards = mock(IdCardService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(cards.verifyPublic(any())).thenReturn(new IdCardService.PublicVerification(true, "VALID", "Asha Rao",
                "Example School", "EDU-1", LocalDate.parse("2026-12-01"), null));
        mvc = MockMvcBuilders.standaloneSetup(new PublicVerificationController(mock(CertificateService.class), cards)).build();
    }

    @Test
    void phoneBrowserIsSentToThePage() throws Exception {
        mvc.perform(get("/api/public/id-cards/verify/" + TOKEN).header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"))
                .andExpect(status().isSeeOther()).andExpect(header().string("Location", "/verify/id-card?code=" + TOKEN));
        verifyNoInteractions(cards);
    }

    @Test
    void appStillGetsData() throws Exception {
        for (String accept : new String[] {"application/json, text/plain, */*", "application/json"}) {
            mvc.perform(get("/api/public/id-cards/verify/" + TOKEN).header("Accept", accept))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.cardholderName").value("Asha Rao"));
        }
    }
}
