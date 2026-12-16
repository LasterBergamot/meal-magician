package hu.lasterbergamot.mealmagician;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The image records its AOT cache with the JVM flags from the {@code Dockerfile}, and Cloud Run
 * starts it with the flags from {@code release.yml}. When the two differ the JVM may ignore the
 * cache, which makes every cold start slower without any error, so this test compares them (#210).
 */
class JvmFlagsTest {

  @Test
  void theImageAndCloudRunUseTheSameJvmFlags() throws IOException {
    String image = only("Dockerfile", "(?m)^ENV JAVA_TOOL_OPTIONS=\"([^\"]+)\"$");
    String cloudRun = only(".github/workflows/release.yml", "\\|JAVA_TOOL_OPTIONS=([^\"|]+)\"");

    assertThat(cloudRun).isEqualTo(image).contains("-XX:TieredStopAtLevel=1");
  }

  private static String only(String file, String pattern) throws IOException {
    List<String> found =
        Pattern.compile(pattern)
            .matcher(Files.readString(Path.of(file)))
            .results()
            .map(match -> match.group(1))
            .toList();
    assertThat(found).as("JVM flags in %s", file).hasSize(1);
    return found.getFirst();
  }
}
