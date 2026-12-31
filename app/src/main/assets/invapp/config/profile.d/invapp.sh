# InVxTermux container -- sourced by every login shell.
#
# Gives the container the same CA/bun environment the APK's wrapper exports,
# so `bun`, `curl` and node behave identically whether you are in the app or
# in the container. No ~/.bashrc edits -- profile.d is the supported hook.
#
# Host bash needs $PREFIX/lib (libandroid-support, libreadline). The proot
# wrapper intentionally sets LD_LIBRARY_PATH to libexec/proot-libs only; if that
# value leaks into an interactive shell, restore the real prefix lib dir.
if [ -n "${PREFIX:-}" ] && [ -d "$PREFIX/lib" ]; then
    case ":${LD_LIBRARY_PATH:-}:" in
        *":$PREFIX/lib:"*|*"$PREFIX/lib:"*) ;;
        *)
            export LD_LIBRARY_PATH="$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
            ;;
    esac
    case ":${LD_LIBRARY_PATH:-}:" in
        *"/libexec/proot-libs:"*|*"${PREFIX}/libexec/proot-libs:"*)
            export LD_LIBRARY_PATH="$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
            ;;
    esac
fi
if [ -f "$PREFIX/lib/invapp/env.sh" ]; then
    . "$PREFIX/lib/invapp/env.sh" 2>/dev/null || true
fi
# Stock login may drop the path redirector and leave only termux-exec.
# Re-inject after profile.d so apt/dpkg still map com.termux → this prefix.
if [ -n "${PREFIX:-}" ]; then
    export TERMUX__PREFIX="${TERMUX__PREFIX:-$PREFIX}"
    case "$PREFIX" in
        */files/usr)
            export TERMUX_APP__LEGACY_DATA_DIR="${TERMUX_APP__LEGACY_DATA_DIR:-${PREFIX%/files/usr}}"
            ;;
    esac
fi
if [ -n "${PREFIX:-}" ] && [ -f "$PREFIX/lib/libinvapp-redirector.so" ]; then
    case ":${LD_PRELOAD:-}:" in
        *":$PREFIX/lib/libinvapp-redirector.so:"*|*"$PREFIX/lib/libinvapp-redirector.so") ;;
        *)
            export LD_PRELOAD="$PREFIX/lib/libinvapp-redirector.so${LD_PRELOAD:+:$LD_PRELOAD}"
            ;;
    esac
fi
