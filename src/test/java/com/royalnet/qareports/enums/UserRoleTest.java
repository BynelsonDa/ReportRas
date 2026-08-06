package com.royalnet.qareports.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserRoleTest {

    @Test
    void infraHeredaQa() {
        assertThat(UserRole.INFRA.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.INFRA, UserRole.QA);
    }

    @Test
    void qaSoloSeRepresentaASiMismo() {
        assertThat(UserRole.QA.impliedRoles()).containsExactly(UserRole.QA);
    }
}
