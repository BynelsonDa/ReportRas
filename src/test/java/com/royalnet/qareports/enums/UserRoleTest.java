package com.royalnet.qareports.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserRoleTest {

    @Test
    void infraHeredaTodaLaJerarquia() {
        assertThat(UserRole.INFRA.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.INFRA, UserRole.QA_LEAD,
                                           UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elLeadHeredaAnalistaYViewer() {
        assertThat(UserRole.QA_LEAD.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.QA_LEAD, UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elAnalistaHeredaViewer() {
        assertThat(UserRole.QA_ANALYST.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elViewerNoHeredaNada() {
        assertThat(UserRole.VIEWER.impliedRoles()).containsExactly(UserRole.VIEWER);
    }
}
