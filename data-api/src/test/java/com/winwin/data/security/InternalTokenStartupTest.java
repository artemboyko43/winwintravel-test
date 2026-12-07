package com.winwin.data.security;

import com.winwin.data.DataApiApplication;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalTokenStartupTest {

    @Test
    void blankTokenPreventsStartup() {
        assertThatThrownBy(() -> startWith("INTERNAL_TOKEN=   "))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("INTERNAL_TOKEN must not be blank");
    }

    @Test
    void missingTokenPreventsStartup() {
        assertThatThrownBy(() -> startWith())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("INTERNAL_TOKEN must not be blank");
    }

    private static void startWith(String... properties) {
        String[] all = new String[properties.length + 1];
        System.arraycopy(properties, 0, all, 0, properties.length);
        all[properties.length] = "spring.main.banner-mode=off";
        new SpringApplicationBuilder(DataApiApplication.class)
                .web(WebApplicationType.NONE)
                .properties(all)
                .run()
                .close();
    }
}
