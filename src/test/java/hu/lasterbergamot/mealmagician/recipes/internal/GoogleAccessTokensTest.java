package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class GoogleAccessTokensTest {

  @Test
  void givesTheTokenAndLoadsTheCredentialsOnlyOnce() {
    var loads = new AtomicInteger();
    var tokens =
        new GoogleAccessTokens(() -> {
          loads.incrementAndGet();
          return GoogleCredentials.create(
              new AccessToken("the-token", Date.from(Instant.now().plusSeconds(1800))));
        });

    assertThat(tokens.accessToken()).isEqualTo("the-token");
    assertThat(tokens.accessToken()).isEqualTo("the-token");
    assertThat(loads).hasValue(1);
  }

  @Test
  void missingCredentialsAreAnUnavailableDriveWithoutTheCause() {
    var tokens =
        new GoogleAccessTokens(() -> {
          throw new IOException("secret detail from google");
        });

    assertThatThrownBy(tokens::accessToken)
        .isInstanceOf(RecipesUnavailableException.class)
        .hasNoCause()
        .message()
        .doesNotContain("secret");
  }

  @Test
  void theScopeIsReadOnlyDrive() {
    assertThat(GoogleAccessTokens.SCOPE).endsWith("/auth/drive.readonly");
  }
}
