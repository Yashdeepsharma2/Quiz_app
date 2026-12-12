#!/usr/bin/env bash
# Host-only checks of pure Kotlin methods; not a Gradle/JUnit/Android test run.
set -euo pipefail
cd "$(dirname "$0")/.."
K="${KOTLINC_HOME:-/tmp/quizx-kotlin/node_modules/kotlin-compiler}"
if [[ ! -x "$K/bin/kotlinc" || ! -f "$K/lib/kotlinx-coroutines-core-jvm.jar" ]]; then
    echo 'Kotlin compiler unavailable. Set KOTLINC_HOME to a Kotlin 2.1.21 compiler with coroutines.' >&2
    exit 1
fi
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
sed '/import org.junit.Test/d;s/@Test fun/fun/' feature/auth/src/test/java/com/studypur/quizx/auth/login/AuthFlowTest.kt > "$T/AuthFlowTest.kt"
sed '/import org.junit.Test/d;s/@Test fun/fun/' app/src/test/java/com/studypur/quizx/auth/session/RoleAccessTest.kt > "$T/RoleAccessTest.kt"
sed '/import org.junit.Test/d;s/@Test fun/fun/' app/src/test/java/com/studypur/quizx/creator/questions/StrictQuestionParserTest.kt > "$T/StrictQuestionParserTest.kt"
cat > "$T/Run.kt" <<'KT'
import com.studypur.quizx.auth.login.AuthFlowTest
import com.studypur.quizx.auth.session.RoleAccessTest
import com.studypur.quizx.creator.questions.StrictQuestionParserTest
fun main() {
    with(AuthFlowTest()) { formValidation(); strictStatusParsing(); signupWaitsForBootstrapAndRetryDoesNotRepeatProvider(); restoredRoleIsNeverTrustedUntilServerAnswers(); providerFailureAndCancellationAreRetryable(); duplicateSubmissionAndLateResultAfterLogoutAreIgnored() }
    with(RoleAccessTest()) { unknownCannotOpenPrivilegedScreens(); verifiedRoleControlsDestinations(); reservedPermissionsStayOutOfMatrix() }
    with(StrictQuestionParserTest()) { goldenNumbered(); goldenCheckmarkUnicode(); malformedNeverDefaultsToAnswerA(); rejectsGapsConflictsAndUnsafeContent(); diagnosticsAndMixedItems() }
    println("14 host-only Kotlin test methods passed (not JUnit or Android)")
}
KT
"$K/bin/kotlinc" \
    common/src/main/java/com/studypur/quizx/auth/session/UserRole.kt \
    common/src/main/java/com/studypur/quizx/auth/session/RoleAccess.kt \
    common/src/main/java/com/studypur/quizx/common/admin/AdminPermission.kt \
    core-firebase/src/main/java/com/studypur/quizx/auth/session/SessionResponse.kt \
    feature/auth/src/main/java/com/studypur/quizx/auth/login/AuthFlow.kt \
    feature/creator/src/main/java/com/studypur/quizx/creator/questions/StrictQuestionParser.kt \
    "$T/AuthFlowTest.kt" "$T/RoleAccessTest.kt" "$T/StrictQuestionParserTest.kt" "$T/Run.kt" \
    -cp "$K/lib/kotlinx-coroutines-core-jvm.jar" -d "$T/tests.jar"
java -cp "$T/tests.jar:app/src/test/resources:$K/lib/*" RunKt
