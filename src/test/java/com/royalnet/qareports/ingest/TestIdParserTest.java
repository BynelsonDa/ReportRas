package com.royalnet.qareports.ingest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TestIdParserTest {

    @Test
    void extraeElArchivoQuitandoLaLinea() {
        assertThat(TestIdParser.specFileOf("atenciones/cobros.spec.ts:12"))
                .isEqualTo("atenciones/cobros.spec.ts");
    }

    @Test
    void laPrimeraCarpetaEsElModulo() {
        assertThat(TestIdParser.moduleFolderOf("atenciones/cobros.spec.ts:12"))
                .isEqualTo("atenciones");
    }

    @Test
    void unSpecEnLaRaizNoTieneModulo() {
        assertThat(TestIdParser.moduleFolderOf("grabacion-sin-refinar.spec.ts:3")).isNull();
    }

    @Test
    void conVariasCarpetasCuentaLaPrimera() {
        assertThat(TestIdParser.moduleFolderOf("atenciones/sub/x.spec.ts:1")).isEqualTo("atenciones");
    }

    @Test
    void toleraUnIdSinNumeroDeLinea() {
        assertThat(TestIdParser.specFileOf("atenciones/cobros.spec.ts")).isEqualTo("atenciones/cobros.spec.ts");
        assertThat(TestIdParser.moduleFolderOf("atenciones/cobros.spec.ts")).isEqualTo("atenciones");
    }

    @Test
    void toleraNuloOVacio() {
        assertThat(TestIdParser.specFileOf(null)).isNull();
        assertThat(TestIdParser.moduleFolderOf(null)).isNull();
        assertThat(TestIdParser.moduleFolderOf("")).isNull();
    }
}
