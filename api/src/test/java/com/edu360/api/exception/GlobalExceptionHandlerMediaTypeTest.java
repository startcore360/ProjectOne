package com.edu360.api.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** F8/F9: an error on an endpoint that produces svg or pdf must still come back as a JSON 400, not a 500. */
class GlobalExceptionHandlerMediaTypeTest {
    record Body(@NotNull UUID institutionId) {}

    @RestController
    @Validated
    static class PrintController {
        @GetMapping(value = "/x/{id}/print.svg", produces = "image/svg+xml")
        String svg(@PathVariable UUID id) { return "<svg/>"; }

        @PostMapping(value = "/x/print/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
        byte[] pdf(@Valid @RequestBody Body body) { return new byte[0]; }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PrintController())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void badPathIdOnSvgEndpointIsJson400() throws Exception {
        mvc.perform(get("/x/not-a-uuid/print.svg"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("TYPE_MISMATCH"));
    }

    @Test
    void emptyBodyOnPdfEndpointIsJson400WithFieldErrors() throws Exception {
        mvc.perform(post("/x/print/pdf").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.fieldErrors.institutionId").exists());
    }
}
