package com.techzone.computer.common.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.remove(CorrelationIdFilter.MDC_KEY);
    }

    @Test
    void preservesSafeClientCorrelationId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER_NAME, "checkout-12345");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) ->
                assertEquals("checkout-12345", MDC.get(CorrelationIdFilter.MDC_KEY)));

        assertEquals("checkout-12345", response.getHeader(CorrelationIdFilter.HEADER_NAME));
    }

    @Test
    void replacesUnsafeClientCorrelationId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER_NAME, "bad value\nforged");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            String generated = MDC.get(CorrelationIdFilter.MDC_KEY);
            assertNotEquals("bad value\nforged", generated);
            assertEquals(36, generated.length());
        });

        assertEquals(36, response.getHeader(CorrelationIdFilter.HEADER_NAME).length());
    }

    @Test
    void removesCorrelationIdFromMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) ->
                assertEquals(36, MDC.get(CorrelationIdFilter.MDC_KEY).length()));

        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }
}
