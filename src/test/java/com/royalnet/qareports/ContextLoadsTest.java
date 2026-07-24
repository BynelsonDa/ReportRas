package com.royalnet.qareports;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class ContextLoadsTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void elContextoArranca() {
        assertThat(context).isNotNull();
    }
}
