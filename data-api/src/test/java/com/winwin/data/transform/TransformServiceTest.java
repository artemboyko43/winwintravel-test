package com.winwin.data.transform;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TransformServiceTest {

    private final TransformService transformService = new TransformService();

    @Test
    void reversesAndUppercasesAscii() {
        assertThat(transformService.transform("hello")).isEqualTo("OLLEH");
    }

    @Test
    void reversesByCodePointSoASurrogatePairStaysIntact() {
        assertThat(transformService.transform("a😀")).isEqualTo("😀A");
    }

    @Test
    void uppercasesWithTheRootLocale() {
        assertThat(transformService.transform("hi")).isEqualTo("IH");
    }
}
