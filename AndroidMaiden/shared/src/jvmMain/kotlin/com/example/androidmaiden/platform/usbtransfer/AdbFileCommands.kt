package com.example.androidmaiden.platform.usbtransfer

/** Fixed Android shell programs. Each command receives paths as quoted positional arguments. */
internal object AdbFileCommands {
    const val ROOT = "cd -P /sdcard && pwd -P"
    const val CONFLICT = 73
    private const val ENTER = """
        root="${'$'}1"
        parent="${'$'}2"
        case "${'$'}parent/" in "${'$'}root/"*) ;; *) exit 74 ;; esac
        cd -P "${'$'}parent" || exit 74
        [ "${'$'}(pwd -P)" = "${'$'}parent" ] || exit 74
        name="${'$'}{3-}"
    """
    private const val EXISTS = """[ -e "./${'$'}name" ] || [ -L "./${'$'}name" ]"""

    val LIST = ENTER + """
        for entry in ./* ./.[!.]* ./..?*; do
            [ ! -L "${'$'}entry" ] || continue
            if [ -d "${'$'}entry" ]; then
                printf 'd\000\000%s\000' "${'$'}{entry#./}"
            elif [ -f "${'$'}entry" ]; then
                size=${'$'}(stat -c %s "${'$'}entry") || exit 74
                printf 'f\000%s\000%s\000' "${'$'}size" "${'$'}{entry#./}"
            fi
        done
    """

    val MKDIR = ENTER + """
        if mkdir "./${'$'}name"; then exit 0; fi
        if $EXISTS; then exit $CONFLICT; fi
        exit 74
    """

    val DOWNLOAD = ENTER + """
        [ -f "./${'$'}name" ] && [ ! -L "./${'$'}name" ] || exit 74
        exec cat "./${'$'}name"
    """

    // mksh noclobber opens a regular file with exclusive creation. The descriptor remains open
    // throughout the copy, so a later rename cannot redirect bytes into a different file.
    val UPLOAD = ENTER + """
        if $EXISTS; then exit $CONFLICT; fi
        expected="${'$'}4"
        set -C
        (
            identity=${'$'}(stat -Lc '%d:%i' /proc/self/fd/3) || exit 75
            printf 'OPEN %s\n' "${'$'}identity"
            cat >&3 || exit 75
            [ "${'$'}(stat -Lc %s /proc/self/fd/3)" = "${'$'}expected" ] || exit 75
        ) 3>"./${'$'}name"
        status=${'$'}?
        [ "${'$'}status" = 0 ] && exit 0
        [ "${'$'}status" = 75 ] && exit 75
        if $EXISTS; then exit $CONFLICT; fi
        exit 74
    """

    val CLEANUP = ENTER + """
        if ! { $EXISTS; }; then exit 0; fi
        [ -f "./${'$'}name" ] && [ ! -L "./${'$'}name" ] || exit 74
        [ "${'$'}(stat -c '%d:%i' "./${'$'}name")" = "${'$'}4" ] || exit 74
        rm "./${'$'}name"
    """

    /** Builds a single remote command with no interpolation inside the fixed script. */
    fun shell(script: String, vararg arguments: String): String =
        (listOf("sh", "-c", script, "androidmaiden") + arguments).joinToString(" ") {
            "'" + it.replace("'", "'\"'\"'") + "'"
        }
}
