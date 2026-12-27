package director.app.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

/** Club logos the player adds on their own computer: pictures in data/media/logos, named after the club. The folder is not part of the project. */
final class Logos {
    private Logos() {}

    /** Parts of a club's name that people leave out or write differently. */
    private static final Set<String> LOOSE = Set.of("fc", "cf", "afc", "ac", "as", "sc", "ssc", "ss", "us", "cd", "ud", "rc", "sv", "vfb", "vfl", "tsg", "fsv", "bsc", "calcio", "club", "de", "the", "1");

    static List<String> words(String name) {
        String s = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('ø', 'o').replace('ł', 'l').replace("ß", "ss").replace("æ", "ae").replace("&", " and ").replaceAll("['’.]", "");
        return Arrays.stream(s.split("[^a-z0-9]+")).filter(w -> !w.isEmpty()).toList();
    }

    private static String loose(String name) { return words(name).stream().filter(w -> !LOOSE.contains(w)).collect(Collectors.joining(" ")); }

    /**
     * Address of the logo for each club that has one. The exact name wins; a shorter form counts only if it can mean a single club.
     *
     * @param dir the media folder, which is served under /media/
     */
    static Map<Long, String> find(Path dir, Map<Long, String> clubs) {
        Path own = dir.resolve("logos");
        if (!Files.isDirectory(own)) return Map.of();
        Map<String, Path> exact = new HashMap<>(), rough = new HashMap<>();
        try (var files = Files.walk(own)) {
            for (Path p : files.filter(Files::isRegularFile).sorted().toList()) {
                String f = p.getFileName().toString();
                int dot = f.lastIndexOf('.');
                if (dot < 1 || !Set.of("png", "svg", "webp", "jpg", "jpeg").contains(f.substring(dot + 1).toLowerCase(Locale.ROOT))) continue;
                exact.putIfAbsent(String.join(" ", words(f.substring(0, dot))), p);
                rough.putIfAbsent(loose(f.substring(0, dot)), p);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        Map<String, Long> same = clubs.values().stream().collect(Collectors.groupingBy(Logos::loose, Collectors.counting()));
        Map<Long, String> out = new HashMap<>();
        clubs.forEach((id, name) -> {
            Path p = exact.get(String.join(" ", words(name)));
            if (p == null && !loose(name).isEmpty() && same.get(loose(name)) == 1) p = rough.get(loose(name));
            if (p != null) out.put(id, address(dir, p));
        });
        return out;
    }

    /** The time of the last change is part of the address, so that a replaced picture appears at once. */
    private static String address(Path dir, Path p) {
        StringBuilder b = new StringBuilder("/media");
        for (Path part : dir.relativize(p)) b.append('/').append(URLEncoder.encode(part.toString(), StandardCharsets.UTF_8).replace("+", "%20"));
        try { return b + "?v=" + Files.getLastModifiedTime(p).toMillis(); } catch (IOException e) { return b.toString(); }
    }
}
