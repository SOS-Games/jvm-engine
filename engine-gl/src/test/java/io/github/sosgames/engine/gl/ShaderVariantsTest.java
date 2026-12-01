package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderVariantsTest {
    private static final String SOURCE = """
            #version 330
            #ifdef TOON
            float shade = 1.0;
            #else
            float shade = dot(n, l);
            #endif
            #ifndef TOON
            float spec = 1.0;
            #endif
            void main() {}
            """;

    @Test
    void enabledFlagKeepsThatBranchAndDefinesIt() {
        String variant = ShaderVariants.preprocess(SOURCE, "TOON");
        assertEquals("""
                #version 330
                #define TOON 1
                float shade = 1.0;
                void main() {}
                """, variant);
        assertFalse(variant.contains("dot(n, l)"));
        assertFalse(variant.contains("spec"));
        assertFalse(variant.contains("#ifdef"));
    }

    @Test
    void disabledFlagKeepsTheElseAndIfndefBranches() {
        String variant = ShaderVariants.preprocess(SOURCE);
        assertEquals("""
                #version 330
                float shade = dot(n, l);
                float spec = 1.0;
                void main() {}
                """, variant);
        assertFalse(variant.contains("#define"));
    }

    @Test
    void nestedFlagsAndDefinedForm() {
        String source = """
                #ifdef A
                outer
                #ifdef B
                inner
                #else
                alt
                #endif
                #endif
                #if defined(A)
                tail
                #endif
                """;
        assertEquals("""
                #define A 1
                outer
                alt
                tail
                """, ShaderVariants.preprocess(source, "A"));
        assertEquals("#define A 1\n#define B 1\nouter\ninner\ntail\n",
                ShaderVariants.preprocess(source, "B", "A"));
        assertEquals("", ShaderVariants.preprocess(source));
    }

    @Test
    void rejectsUnclosedAndUnsupportedExpressions() {
        assertThrows(IllegalArgumentException.class, () -> ShaderVariants.preprocess("#ifdef A\nkeep\n"));
        IllegalArgumentException bad = assertThrows(IllegalArgumentException.class,
                () -> ShaderVariants.preprocess("#if A && B\nx\n#endif\n"));
        assertTrue(bad.getMessage().contains("unsupported"));
    }
}
