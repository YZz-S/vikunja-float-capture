package io.github.yzzs.vikunjafloat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Orders tasks parent → subtasks (indented). Cycle-safe. */
final class Tree {
    static final class Row {
        final JSONObject t;
        final int depth;

        Row(JSONObject t, int depth) {
            this.t = t;
            this.depth = depth;
        }
    }

    static List<Row> order(JSONArray arr) {
        List<Row> out = new ArrayList<>();
        Map<Long, JSONObject> byId = new LinkedHashMap<>();
        List<Long> seq = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject t = arr.optJSONObject(i);
            if (t == null) {
                continue;
            }
            long id = t.optLong("id");
            byId.put(id, t);
            seq.add(id);
        }
        Map<Long, List<Long>> kids = new LinkedHashMap<>();
        List<Long> roots = new ArrayList<>();
        for (Long id : seq) {
            JSONObject t = byId.get(id);
            long pid = t.optLong("parent_id", 0);
            if (pid > 0 && pid != id && byId.containsKey(pid)) {
                List<Long> l = kids.get(pid);
                if (l == null) {
                    l = new ArrayList<>();
                    kids.put(pid, l);
                }
                l.add(id);
            } else {
                roots.add(id);
            }
        }
        Set<Long> seen = new HashSet<>();
        for (Long r : roots) {
            walk(r, 0, byId, kids, seen, out);
        }
        for (Long id : seq) { // leftover cycle members
            if (!seen.contains(id)) {
                walk(id, 0, byId, kids, seen, out);
            }
        }
        return out;
    }

    private static void walk(Long id, int depth, Map<Long, JSONObject> byId,
                             Map<Long, List<Long>> kids, Set<Long> seen, List<Row> out) {
        if (seen.contains(id)) {
            return;
        }
        seen.add(id);
        if (depth > 4) {
            depth = 4;
        }
        out.add(new Row(byId.get(id), depth));
        List<Long> l = kids.get(id);
        if (l != null) {
            for (Long c : l) {
                walk(c, depth + 1, byId, kids, seen, out);
            }
        }
    }
}
