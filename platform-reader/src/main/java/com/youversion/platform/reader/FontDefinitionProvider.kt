package com.youversion.platform.reader

/** Supplies the host app's own fonts, which the reader's font settings list after its built-in fonts. */
public interface FontDefinitionProvider {
    /** The host app's fonts, in the order the font settings list them. The reader asks once, when it starts. */
    public fun fonts(): List<FontDefinition>
}
