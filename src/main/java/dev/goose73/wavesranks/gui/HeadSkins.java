package dev.goose73.wavesranks.gui;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.MojangSkinParser;
import dev.goose73.wavesranks.logic.SkinProfiles;
import org.bukkit.Bukkit;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caches completed head textures for player names. Lookups hit Mojang's HTTP
 * APIs directly, always on an async scheduler task - never on the main thread.
 * Paper's {@code PlayerProfile.update()} is deliberately not used: on an
 * offline-mode server it derives offline UUIDs that Mojang does not know, so
 * it can never fetch a skin there. Failures are cached too, so a name is not
 * retried on every GUI open (one concise warning per name).
 */
@SuppressWarnings("deprecation") // Bukkit's profile factory/type is deprecated for removal
public final class HeadSkins {

    private static final String ACCOUNT_API = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String SESSION_API = "https://sessionserver.mojang.com/session/minecraft/profile/";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final WavesRanksPlugin plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    /** lowercase name -> Optional.of(profile) when done, Optional.empty() when failed. */
    private final Map<String, Optional<PlayerProfile>> cache = new ConcurrentHashMap<>();
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public HeadSkins(WavesRanksPlugin plugin) {
        this.plugin = plugin;
    }

    /** The cached profile, or null when not looked up yet (or the lookup failed). */
    public PlayerProfile cached(String name) {
        if (name == null) {
            return null;
        }
        return cache.get(name.toLowerCase(Locale.ROOT)).orElse(null);
    }

    /** Starts an async texture lookup unless one is already done or running. */
    public void ensure(String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        if (cache.containsKey(key) || !inFlight.add(key)) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> lookup(name, key));
    }

    /** Pre-warms the cache for every listed player (called on enable). */
    public void prewarm(Iterable<String> names) {
        for (String name : names) {
            ensure(name);
        }
    }

    private void lookup(String name, String key) {
        Optional<PlayerProfile> result = Optional.empty();
        String failure = null;
        try {
            // 1) name -> account id (204/404 = the account does not exist)
            String accountBody = get(ACCOUNT_API + encode(name), "profile API");
            if (accountBody == null) {
                throw new LookupException("account not found");
            }
            MojangSkinParser.Account account = MojangSkinParser.parseAccount(accountBody)
                    .orElseThrow(() -> new LookupException("unparseable profile response"));

            // 2) account id -> textures property -> SKIN url + model
            String sessionBody = get(SESSION_API + account.id(), "session API");
            if (sessionBody == null) {
                throw new LookupException("profile not found");
            }
            MojangSkinParser.Skin skin = MojangSkinParser.parseSessionProfile(sessionBody)
                    .orElseThrow(() -> new LookupException("no skin data"));

            // 3) build the profile with the explicit online UUID
            PlayerProfile profile = buildProfile(account, skin);
            if (SkinProfiles.isUsable(
                    profile.getUniqueId() != null,
                    profile.getTextures() != null,
                    profile.isComplete())) {
                result = Optional.of(profile);
            } else {
                failure = "profile incomplete";
            }
        } catch (LookupException ex) {
            failure = ex.getMessage();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failure = "interrupted";
        } catch (HttpTimeoutException ex) {
            failure = "timed out";
        } catch (Throwable t) {
            failure = shortReason(t);
        }

        cache.put(key, result);
        inFlight.remove(key);
        if (failure != null) {
            // One concise line per name; the cache keeps it from repeating.
            plugin.getLogger().warning("Head skin lookup failed for " + name + " (" + failure + ")");
        }
        // Back on the main thread: refresh any open GUIs that show this player.
        Bukkit.getScheduler().runTask(plugin, () -> plugin.gui().refreshOpen());
    }

    /** GET helper: body for 200, null for 204/404, LookupException otherwise. */
    private String get(String url, String api) throws LookupException, IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        if (status == 200) {
            return response.body();
        }
        if (status == 204 || status == 404) {
            return null;
        }
        throw new LookupException("HTTP " + status + " from " + api);
    }

    /** Builds a profile carrying the online UUID, canonical name and skin. */
    private static PlayerProfile buildProfile(MojangSkinParser.Account account, MojangSkinParser.Skin skin)
            throws MalformedURLException {
        PlayerProfile profile = Bukkit.createPlayerProfile(toUuid(account.id()), account.name());
        PlayerTextures textures = profile.getTextures();
        textures.setSkin(URI.create(skin.url()).toURL(),
                skin.slim() ? PlayerTextures.SkinModel.SLIM : PlayerTextures.SkinModel.CLASSIC);
        profile.setTextures(textures);
        return profile;
    }

    /** "069a79f4..." (32 hex) to the dashed form UUID.fromString needs. */
    private static UUID toUuid(String undashed) {
        String dashed = undashed.substring(0, 8) + '-' + undashed.substring(8, 12) + '-'
                + undashed.substring(12, 16) + '-' + undashed.substring(16, 20) + '-'
                + undashed.substring(20);
        return UUID.fromString(dashed);
    }

    private static String encode(String name) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    /** Short single-line reason for a failed lookup (no stack traces). */
    private static String shortReason(Throwable error) {
        String reason = error.getClass().getSimpleName();
        String message = error.getMessage();
        if (message != null && !message.isBlank()) {
            if (message.length() > 80) {
                message = message.substring(0, 80) + "...";
            }
            reason += ": " + message;
        }
        return reason;
    }

    /** Lookup failure carrying a short, loggable reason. */
    private static final class LookupException extends Exception {
        LookupException(String reason) {
            super(reason);
        }
    }

    /** Drops every cached profile (plugin disable). */
    public void clear() {
        cache.clear();
        inFlight.clear();
    }
}
