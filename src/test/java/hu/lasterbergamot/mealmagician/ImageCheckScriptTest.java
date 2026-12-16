package hu.lasterbergamot.mealmagician;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code scripts/image_check.sh} turns the monthly scan of the live image (#215) into an issue for
 * the owner. A small stand-in for {@code gh} writes down what the script would do on GitHub.
 */
class ImageCheckScriptTest {

  private static final Path SCRIPT = Path.of("scripts/image_check.sh").toAbsolutePath();

  @TempDir Path dir;

  @BeforeEach
  void standInForGh() throws Exception {
    Path gh = dir.resolve("gh");
    // Answers `issue list` from a file; for everything else it logs the arguments and the body.
    Files.writeString(
        gh,
        """
        #!/usr/bin/env bash
        if [[ "$1 $2" == "issue list" ]]; then cat "$CALLS/open"; exit 0; fi
        printf '%s\\n' "$*" >>"$CALLS/calls"
        while [[ $# -gt 0 ]]; do
          if [[ "$1" == --body-file ]]; then cp "$2" "$CALLS/body"; fi
          shift
        done
        """);
    assertThat(gh.toFile().setExecutable(true)).isTrue();
    Files.writeString(dir.resolve("open"), "");
    Files.writeString(dir.resolve("calls"), "");
    Files.writeString(dir.resolve("body"), "");
  }

  @Test
  void aProblemInSeveralPackagesCountsOnce() throws Exception {
    Path report =
        Files.writeString(
            dir.resolve("r.json"),
            """
            {"Results": [
              {"Vulnerabilities": [{"VulnerabilityID": "CVE-1"}, {"VulnerabilityID": "CVE-1"}]},
              {"Target": "clean"},
              {"Vulnerabilities": [{"VulnerabilityID": "CVE-2"}]}]}
            """);

    assertThat(run("count", report.toString()).trim()).isEqualTo("2");
    assertThat(run("count", scan("none.json", 0)).trim()).isEqualTo("0");
  }

  @Test
  void aCleanLiveVersionTellsNobody() throws Exception {
    report(0, 0, true);

    assertThat(calls()).isEmpty();
  }

  @Test
  void aProblemOpensAnIssueAssignedToTheOwner() throws Exception {
    report(3, 0, true);

    assertThat(calls())
        .contains("issue create")
        .contains("--assignee the-owner")
        .contains("--label type:security");
    assertThat(body())
        .contains("The live version (v1.0.12) has **3 known problems**")
        .contains("a release is all it takes")
        .contains("/actions/workflows/release.yml")
        .doesNotContain("Dependabot")
        .doesNotContain("trial");
  }

  @Test
  void whenAReleaseFixesOnlySomeItAlsoPointsToDependabot() throws Exception {
    report(3, 1, true);

    assertThat(body())
        .contains("still has 1 known problem.")
        .contains("/actions/workflows/release.yml")
        .contains("/pulls/app%2Fdependabot");
  }

  @Test
  void whenAReleaseFixesNothingItDoesNotSendTheOwnerToReleaseByHand() throws Exception {
    report(2, 2, true);

    assertThat(body())
        .contains("A release alone does not help")
        .contains("/pulls/app%2Fdependabot")
        .doesNotContain("/actions/workflows/release.yml");
  }

  @Test
  void withoutATrialBuildTheOwnerStillHearsAboutTheProblem() throws Exception {
    run("report", scan("live.json", 3), "", true);

    assertThat(calls()).contains("issue create").contains("--assignee the-owner");
    assertThat(body())
        .contains("The live version (v1.0.12) has **3 known problems**")
        .contains("the trial build from `main` failed")
        .contains("again by hand")
        .doesNotContain("/actions/workflows/release.yml")
        .doesNotContain("Dependabot");
  }

  @Test
  void theReportNeverNamesAProblemBecauseTheRepoIsPublic() throws Exception {
    String output = report(3, 1, true);

    assertThat(output + calls() + body()).doesNotContain("CVE-");
  }

  @Test
  void anOpenIssueGetsACommentInsteadOfASecondIssue() throws Exception {
    Files.writeString(dir.resolve("open"), "42\n");

    report(3, 0, true);

    assertThat(calls()).contains("issue comment 42").doesNotContain("issue create");
  }

  @Test
  void aCleanLiveVersionClosesTheOpenIssue() throws Exception {
    Files.writeString(dir.resolve("open"), "42\n");

    report(0, 0, true);

    assertThat(calls()).contains("issue close 42");
  }

  @Test
  void aTrialOnAnotherVersionSaysSoAndNeverClosesTheIssue() throws Exception {
    Files.writeString(dir.resolve("open"), "42\n");

    report(0, 0, false);
    assertThat(calls()).isEmpty();

    report(3, 0, false);
    assertThat(body()).contains("This is a trial, there is nothing to do.");
  }

  private String report(int live, int fresh, boolean isLive) throws Exception {
    return run("report", scan("live.json", live), scan("fresh.json", fresh), isLive);
  }

  /** A Trivy report with the given number of different problems. */
  private String scan(String name, int problems) throws Exception {
    String list =
        IntStream.range(0, problems)
            .mapToObj(number -> "{\"VulnerabilityID\": \"CVE-" + number + "\"}")
            .collect(Collectors.joining(","));
    Path file = dir.resolve(name);
    Files.writeString(file, "{\"Results\": [{\"Vulnerabilities\": [" + list + "]}]}");
    return file.toString();
  }

  private String calls() throws Exception {
    return Files.readString(dir.resolve("calls"));
  }

  private String body() throws Exception {
    return Files.readString(dir.resolve("body"));
  }

  private String run(String command, String file) throws Exception {
    return start(new ProcessBuilder(List.of("bash", SCRIPT.toString(), command, file)));
  }

  private String run(String command, String live, String fresh, boolean isLive) throws Exception {
    ProcessBuilder builder = new ProcessBuilder("bash", SCRIPT.toString(), command);
    builder.environment().put("LIVE_REPORT", live);
    builder.environment().put("FRESH_REPORT", fresh);
    builder.environment().put("IS_LIVE", String.valueOf(isLive));
    builder.environment().put("VERSION", "1.0.12");
    builder.environment().put("OWNER", "the-owner");
    builder.environment().put("REPO_URL", "https://github.com/the-owner/the-repo");
    return start(builder);
  }

  private String start(ProcessBuilder builder) throws Exception {
    builder.redirectErrorStream(true);
    builder.environment().put("CALLS", dir.toString());
    builder.environment().merge("PATH", "", (path, none) -> dir + File.pathSeparator + path);
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes());
    assertThat(process.waitFor()).as(output).isZero();
    return output;
  }
}
