package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the recipes module, under {@code mm.recipes} (PLAN.md D34).
 *
 * @param enabled the master switch; {@code false} (the default) means nothing in the module calls
 *     Google, needs credentials or answers a request
 * @param account the address of the app's runtime service account. Owners share their folder with
 *     it, and the folder page shows it. Only displayed, never used to call Google (the token comes
 *     from the runtime itself). {@code ProductionConfigGuard} requires it when the module is on
 * @param timeout how long one call to Drive may take, to connect and to read the answer (default 5
 *     seconds)
 * @param contentTimeout how long reading one file's content may take (default 20 seconds); longer
 *     than {@code timeout}, because a scanned recipe can be several megabytes
 * @param indexTtl how long a folder's file list is kept before it is loaded again (default 10
 *     minutes); the folder page has a refresh button for a sooner reload
 * @param emptyIndexTtl how long a list with <em>no</em> file is kept (default 1 minute). A folder
 *     shared a moment ago answers {@code 200} while listing it still gives no files for a few
 *     minutes (the share is passed on slowly, #197), so an empty list is probably not final and
 *     must not be kept for the whole {@code indexTtl}
 * @param maxFiles the most files one list holds (default 2000); more sets the list's {@code
 *     truncated} flag
 * @param maxFolders the most folders one list walks, the connected one included (default 200); more
 *     sets {@code truncated}, so a very deep or wide tree cannot keep a request busy
 */
@ConfigurationProperties(prefix = "mm.recipes")
public record RecipesProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String account,
    @DefaultValue("5s") Duration timeout,
    @DefaultValue("20s") Duration contentTimeout,
    @DefaultValue("10m") Duration indexTtl,
    @DefaultValue("1m") Duration emptyIndexTtl,
    @DefaultValue("2000") int maxFiles,
    @DefaultValue("200") int maxFolders) {}
