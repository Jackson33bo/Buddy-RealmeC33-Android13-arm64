#!/usr/bin/env bash
# Runs the JVM tests of the speed work. Needs only a JDK.
set -euo pipefail
cd "$(dirname "$0")/.."
S=app/src/main/java/app/buddy/assistant
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" $S/UiSignal.java $S/ActionQueue.java $S/FrameDiff.java $S/StrokeHit.java $S/QuickOpen.java $S/Said.java $S/ProjectZip.java tests/ProjectZipTests.java $S/Lessons.java tests/LessonsTests.java $S/ScreenMarks.java tests/ScreenMarksTests.java $S/Insist.java tests/InsistTests.java $S/AccountRules.java tests/AccountRulesTests.java $S/Facts.java $S/Shortcuts.java tests/FactsTests.java $S/Memory.java tests/MemoryTests.java $S/AutoRules.java tests/AutoRulesTests.java tests/SpeedTests.java tests/QuickOpenTests.java $S/LocalOrder.java tests/LocalOrderTests.java $S/WaitPhrase.java tests/WaitPhraseTests.java $S/Spelling.java tests/SpellingTests.java $S/LiveOrder.java tests/LiveOrderTests.java $S/Sight.java tests/SightTests.java $S/TwoHands.java tests/TwoHandsTests.java $S/Places.java $S/Plan.java $S/Correction.java $S/ScreenPrint.java tests/PlacesTests.java $S/ScreenRows.java tests/ScreenRowsTests.java $S/ShortPlan.java tests/ShortPlanTests.java
java -cp "$OUT" app.buddy.assistant.SpeedTests
java -cp "$OUT" app.buddy.assistant.QuickOpenTests
java -cp "$OUT" app.buddy.assistant.LocalOrderTests
java -cp "$OUT" app.buddy.assistant.WaitPhraseTests
java -cp "$OUT" app.buddy.assistant.SpellingTests
java -cp "$OUT" app.buddy.assistant.LiveOrderTests
java -cp "$OUT" app.buddy.assistant.SightTests
java -cp "$OUT" app.buddy.assistant.TwoHandsTests
java -cp "$OUT" app.buddy.assistant.PlacesTests
java -cp "$OUT" app.buddy.assistant.ProjectZipTests
java -cp "$OUT" app.buddy.assistant.LessonsTests
java -cp "$OUT" app.buddy.assistant.ScreenMarksTests
java -cp "$OUT" app.buddy.assistant.AutoRulesTests
java -cp "$OUT" app.buddy.assistant.MemoryTests
java -cp "$OUT" app.buddy.assistant.InsistTests
java -cp "$OUT" app.buddy.assistant.AccountRulesTests
java -cp "$OUT" app.buddy.assistant.FactsTests
java -cp "$OUT" app.buddy.assistant.ScreenRowsTests
java -cp "$OUT" app.buddy.assistant.ShortPlanTests
