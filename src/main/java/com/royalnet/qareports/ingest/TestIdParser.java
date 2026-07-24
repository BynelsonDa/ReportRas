package com.royalnet.qareports.ingest;

/**
 * RunQA identifica cada prueba como "<ruta del spec>:<línea>", con la ruta
 * relativa al testDir de Playwright y siempre con "/". La primera carpeta de esa
 * ruta es el área funcional (el módulo); un spec en la raíz es una grabación sin
 * refinar y no pertenece a ningún módulo.
 */
public final class TestIdParser {

    private TestIdParser() {}

    public static String specFileOf(String testId) {
        if (testId == null || testId.isBlank()) return null;
        int colon = testId.lastIndexOf(':');
        return colon > 0 ? testId.substring(0, colon) : testId;
    }

    public static String moduleFolderOf(String testId) {
        String file = specFileOf(testId);
        if (file == null) return null;
        int slash = file.indexOf('/');
        return slash > 0 ? file.substring(0, slash) : null;
    }
}
