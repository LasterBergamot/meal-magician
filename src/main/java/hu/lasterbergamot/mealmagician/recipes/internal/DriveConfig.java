package hu.lasterbergamot.mealmagician.recipes.internal;

import com.google.auth.oauth2.GoogleCredentials;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Wires the module's settings and, only when the module is on, the real Drive client.
 *
 * <p>The settings bean is always there, so {@code RecipeService} can say whether the module is on.
 * The gateway exists only with {@code mm.recipes.enabled=true} and without the {@code fake-drive}
 * profile; with the switch off, no Google class is touched and no credentials are looked for. The
 * credentials are the runtime's own (Application Default Credentials), found on the first call,
 * never at start-up.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RecipesProperties.class)
class DriveConfig {

  /** The real Drive client, present while {@code mm.recipes.enabled=true} outside the fake. */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnProperty(prefix = "mm.recipes", name = "enabled", havingValue = "true")
  @Profile("!fake-drive")
  static class RealDrive {

    /**
     * The Drive client.
     *
     * @param properties the module's settings
     * @return the client; creating it makes no call to Google
     */
    @Bean
    DriveGateway driveGateway(RecipesProperties properties) {
      return GoogleDriveGateway.create(
          properties, new GoogleAccessTokens(GoogleCredentials::getApplicationDefault));
    }
  }
}
