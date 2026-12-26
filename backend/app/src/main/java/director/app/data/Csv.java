package director.app.data;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Minimal CSV reader: header row, quoted fields, UTF-8. */
final class Csv {
    private Csv() {}

    static List<Map<String, String>> read(String resource) throws IOException {
        List<List<String>> lines = parse(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8));
        List<Map<String, String>> out = new ArrayList<>();
        List<String> head = lines.getFirst();
        for (List<String> l : lines.subList(1, lines.size())) {
            if (l.size() != head.size()) throw new IOException(resource + ": expected " + head.size() + " fields, got " + l);
            Map<String, String> m = new HashMap<>();
            for (int i = 0; i < head.size(); i++) m.put(head.get(i), l.get(i));
            out.add(m);
        }
        return out;
    }

    static List<List<String>> parse(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder f = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') { f.append('"'); i++; } else if (c == '"') quoted = false; else f.append(c);
            } else if (c == '"') quoted = true;
            else if (c == ',') { row.add(f.toString()); f.setLength(0); }
            else if (c == '\n') { row.add(f.toString()); f.setLength(0); if (row.size() > 1 || !row.getFirst().isBlank()) rows.add(row); row = new ArrayList<>(); }
            else if (c != '\r') f.append(c);
        }
        if (!f.isEmpty() || !row.isEmpty()) { row.add(f.toString()); rows.add(row); }
        return rows;
    }
}
