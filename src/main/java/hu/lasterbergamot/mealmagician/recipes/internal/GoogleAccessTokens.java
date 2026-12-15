package hu.lasterbergamot.mealmagician.recipes.internal;

import com.google.auth.oauth2.GoogleCredentials;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.io.IOException;
import java.util.List;

/**
 * Tokens for the Drive client from Google's application default credentials: on Cloud Run the
 * runtime service account, asked through the metadata server, so there is no key anywhere; on a
 * developer machine whatever {@code gcloud auth application-default login} stored.
 *
 * <p>The library keeps the token and renews it shortly before it expires, from the lifetime Google
 * reports ({@code expires_in}, about 1 800 seconds in the trial of #197, not an hour), so this
 * class never counts time itself.
 */
public final class GoogleAccessTokens implements AccessTokens {

  /** Read-only Drive access: needed because searching inside files requires it (D34). */
  static final String SCOPE = "https://www.googleapis.com/auth/drive.readonly";

  /** Finds the credentials once; separate so a test can supply some without touching Google. */
  @FunctionalInterface
  public interface CredentialsLoader {

    /**
     * Loads the credentials.
     *
     * @return the credentials
     * @throws IOException if there are none
     */
    GoogleCredentials load() throws IOException;
  }

  private final CredentialsLoader loader;
  private volatile GoogleCredentials credentials;

  /**
   * Creates the token source.
   *
   * @param loader how to find the credentials; called on first use
   */
  public GoogleAccessTokens(CredentialsLoader loader) {
    this.loader = loader;
  }

  @Override
  public String accessToken() {
    try {
      GoogleCredentials current = credentials();
      // Refreshes when the token is missing or about to expire; does nothing otherwise.
      current.getRequestMetadata();
      return current.getAccessToken().getTokenValue();
    } catch (IOException failure) {
      // The cause can carry addresses or ids from Google's error body: leave it out.
      throw new RecipesUnavailableException("No Drive access token could be obtained", null);
    }
  }

  private GoogleCredentials credentials() throws IOException {
    GoogleCredentials current = credentials;
    if (current == null) {
      current = loader.load().createScoped(List.of(SCOPE));
      credentials = current;
    }
    return current;
  }
}
