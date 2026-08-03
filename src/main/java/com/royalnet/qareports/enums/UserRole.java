package com.royalnet.qareports.enums;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Roles del sistema, declarados de mayor a menor alcance.
 *
 * El orden de las constantes ES la jerarquía: cada rol hereda los permisos de
 * todos los que están declarados debajo. Por eso INFRA alcanza tanto el panel
 * administrativo como la ingesta de RunQA sin necesitar una segunda cuenta.
 *
 * No reordenar las constantes: cambiaría los permisos de todo el sistema.
 */
public enum UserRole {
    INFRA,
    QA_LEAD,
    QA_ANALYST,
    VIEWER;

    /** Este rol más todos los que hereda. */
    public Set<UserRole> impliedRoles() {
        return Collections.unmodifiableSet(EnumSet.range(this, VIEWER));
    }
}
