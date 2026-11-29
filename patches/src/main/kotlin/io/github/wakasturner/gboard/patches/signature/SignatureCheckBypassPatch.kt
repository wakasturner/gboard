package io.github.wakasturner.gboard.patches.signature

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import io.github.wakasturner.gboard.patches.shared.Constants.COMPATIBILITY_GBOARD

/**
 * Gboard checks its own signing certificate when it starts, and throws when it is not one of
 * Google's:
 *
 * ```
 * if (SignatureUtils.isGoogleSigned(context, context.getPackageName())) return;
 * throw new IllegalStateException("APK is signed by unrecognized certificates: " + digest);
 * ```
 *
 * A patched APK is signed with a new certificate, so this check always fails. This fingerprint
 * finds the call by the exception message that follows it.
 */
internal object StartupSignatureCheckFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            opcodes = listOf(Opcode.INVOKE_STATIC),
            parameters = listOf("Landroid/content/Context;", "Ljava/lang/String;"),
            returnType = "Z",
        ),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        string("APK is signed by unrecognized certificates: ", MatchAfterWithin(20)),
    ),
)

/**
 * Makes the startup self-check pass. Only the result of that one call is overridden: the
 * signature check itself is left as it is, so any other code that uses it to check other apps
 * still gets real answers.
 *
 * Not shown in Morphe Manager. Every patch here depends on it, because every patched APK is
 * re-signed.
 */
internal val signatureCheckBypassPatch = patch(
    description = "Lets the re-signed Gboard start by passing its startup signature self-check.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    execute {
        val moveResult = StartupSignatureCheckFingerprint.instructionMatches[1]
        val register = moveResult.getInstruction<OneRegisterInstruction>().registerA
        val const = if (register <= 15) "const/4" else "const/16"

        StartupSignatureCheckFingerprint.method.addInstruction(
            moveResult.index + 1,
            "$const v$register, 0x1",
        )
    }
}
