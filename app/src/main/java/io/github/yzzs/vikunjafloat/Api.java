package io.github.yzzs.vikunjafloat;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Minimal Vikunja REST client (API token auth). */
final class Api {
    interface Cb<T> {
        void ok(T data);

        void fail(String err);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static String base(String server) {
        String s = server == null ? "" : server.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    // Returns {httpCode, body}
    private static String[] call(String method, String url, String token, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            if (body != null) {
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes(StandardCharsets.UTF_8));
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String resp = is == null ? "" : readAll(is);
            return new String[]{String.valueOf(code), resp};
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        is.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String abbrev(String s) {
        if (s == null) {
            return "";
        }
        s = s.trim();
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }

    static void createTask(final String server, final String token, final long projectId,
                           final String title, final int priority,
                           final String dueIso, final Integer reminderOffset,
                           final long repeatAfter, final int repeatMode,
                           final Cb<Long> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("title", title);
                    if (priority > 0) {
                        payload.put("priority", priority);
                    }
                    if (dueIso != null && !dueIso.isEmpty()) {
                        payload.put("due_date", dueIso);
                    }
                    if (reminderOffset != null) {
                        JSONObject rm = new JSONObject();
                        rm.put("relative_to", "due_date");
                        rm.put("relative_period", reminderOffset.intValue());
                        JSONArray rms = new JSONArray();
                        rms.put(rm);
                        payload.put("reminders", rms);
                    }
                    if (repeatAfter > 0) {
                        payload.put("repeat_after", repeatAfter);
                    }
                    if (repeatMode > 0) {
                        payload.put("repeat_mode", repeatMode);
                    }
                    // Vikunja creates tasks in a project with PUT (not POST)
                    String url = base(server) + "/api/v1/projects/" + projectId + "/tasks";
                    String[] r = call("PUT", url, token, payload.toString());
                    int code = Integer.parseInt(r[0]);
                    if (code == 200 || code == 201) {
                        long id = -1;
                        try {
                            id = new JSONObject(r[1]).optLong("id", -1);
                        } catch (Exception ignored) {
                        }
                        final long fid = id;
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(fid);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** GET /api/v1/projects/{id} — used to resolve titles for projects missing from the list endpoint. */
    static void getProject(final String server, final String token, final long id, final Cb<JSONObject> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String[] r = call("GET", base(server) + "/api/v1/projects/" + id, token, null);
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        final JSONObject o = new JSONObject(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(o);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** Make childId a subtask of parentId: PUT /api/v1/tasks/{parentId}/relations. */
    static void addSubtask(final String server, final String token, final long parentId,
                           final long childId, final Cb<Void> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("relation_kind", "subtask");
                    body.put("other_task_id", childId);
                    String[] r = call("PUT", base(server) + "/api/v1/tasks/" + parentId + "/relations",
                            token, body.toString());
                    int code = Integer.parseInt(r[0]);
                    if (code == 200 || code == 201) {
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(null);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** Map one raw Vikunja task to the compact shape the app uses. */
    private static JSONObject normalizeTask(JSONObject p) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", p.optLong("id"));
        o.put("title", p.optString("title"));
        o.put("project_id", p.optLong("project_id", 0));
        o.put("done", p.optBoolean("done", false));
        JSONArray lbls = p.optJSONArray("labels");
        StringBuilder lblSb = new StringBuilder();
        if (lbls != null) {
            for (int i = 0; i < lbls.length(); i++) {
                JSONObject l = lbls.optJSONObject(i);
                if (l == null) {
                    continue;
                }
                String lt = l.optString("title", "");
                if (lt.isEmpty()) {
                    continue;
                }
                if (lblSb.length() > 0) {
                    lblSb.append("、");
                }
                lblSb.append(lt);
            }
        }
        o.put("labels", lblSb.toString());
        o.put("percent_done", p.optDouble("percent_done", 0));
        String dueAt = p.optString("due_date", "");
        if (dueAt.startsWith("0001")) {
            dueAt = "";
        }
        o.put("due_at", dueAt);
        String due = dueAt;
        if (due.length() >= 10) {
            due = due.substring(0, 10);
        }
        o.put("due", due);
        o.put("priority", p.optInt("priority", 0));
        String remAt = "";
        boolean hasRem = false;
        int remOff = 0;
        JSONArray rems = p.optJSONArray("reminders");
        if (rems != null && rems.length() > 0) {
            JSONObject r0 = rems.optJSONObject(0);
            if (r0 != null) {
                remAt = r0.optString("reminder", "");
                hasRem = true;
                remOff = r0.optInt("relative_period", 0);
            }
        }
        o.put("reminder_at", remAt);
        o.put("has_rem", hasRem);
        o.put("rem_off", remOff);
        o.put("repeat_after", p.optLong("repeat_after", 0));
        o.put("repeat_mode", p.optInt("repeat_mode", 0));
        JSONObject rel = p.optJSONObject("related_tasks");
        int subTotal = 0;
        int subDone = 0;
        long parentId = 0;
        String parentTitle = "";
        if (rel != null) {
            JSONArray subs = rel.optJSONArray("subtask");
            if (subs != null) {
                subTotal = subs.length();
                for (int i = 0; i < subs.length(); i++) {
                    JSONObject s = subs.optJSONObject(i);
                    if (s != null && s.optBoolean("done", false)) {
                        subDone++;
                    }
                }
            }
            JSONArray pars = rel.optJSONArray("parenttask");
            if (pars != null && pars.length() > 0) {
                JSONObject p0 = pars.optJSONObject(0);
                if (p0 != null) {
                    parentId = p0.optLong("id", 0);
                    parentTitle = p0.optString("title", "");
                }
            }
        }
        o.put("sub_total", subTotal);
        o.put("sub_done", subDone);
        o.put("parent_id", parentId);
        o.put("parent_title", parentTitle);
        return o;
    }

    /** Map raw Vikunja tasks to the compact shape the app uses. */
    private static JSONArray normalizeTasks(JSONArray arr) throws Exception {
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.optJSONObject(i);
            if (p == null) {
                continue;
            }
            out.put(normalizeTask(p));
        }
        return out;
    }

    /** GET one task, normalized. */
    static void getTask(final String server, final String token, final long taskId, final Cb<JSONObject> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String[] r = call("GET", base(server) + "/api/v1/tasks/" + taskId, token, null);
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        final JSONObject o = normalizeTask(new JSONObject(r[1]));
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(o);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** Subtasks of a task: GET /tasks/{id} → related_tasks.subtask → [{id,title,done}]. */
    static void getSubtasks(final String server, final String token, final long taskId, final Cb<JSONArray> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String[] r = call("GET", base(server) + "/api/v1/tasks/" + taskId, token, null);
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        JSONObject raw = new JSONObject(r[1]);
                        JSONObject rel = raw.optJSONObject("related_tasks");
                        JSONArray subs = rel == null ? null : rel.optJSONArray("subtask");
                        JSONArray out = new JSONArray();
                        if (subs != null) {
                            for (int i = 0; i < subs.length(); i++) {
                                JSONObject sb = subs.optJSONObject(i);
                                if (sb == null) {
                                    continue;
                                }
                                JSONObject o = new JSONObject();
                                o.put("id", sb.optLong("id"));
                                o.put("title", sb.optString("title"));
                                o.put("done", sb.optBoolean("done", false));
                                out.put(o);
                            }
                        }
                        final JSONArray fout = out;
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(fout);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** Blocking: unfinished tasks across ALL projects with a due date in [-72h, +14d]. */
    static JSONArray listUpcomingBlocking(String server, String token) throws Exception {
        JSONArray out = new JSONArray();
        String filter = "done = false && due_date > now-72h && due_date < now+14d";
        String enc = URLEncoder.encode(filter, "UTF-8");
        for (int page = 1; page <= 5; page++) {
            String url = base(server) + "/api/v1/tasks?filter=" + enc
                    + "&per_page=50&page=" + page + "&sort_by=due_date&order_by=asc";
            String[] r = call("GET", url, token, null);
            int code = Integer.parseInt(r[0]);
            if (code != 200) {
                throw new IllegalStateException("HTTP " + code + " " + abbrev(r[1]));
            }
            JSONArray arr = new JSONArray(r[1]);
            JSONArray norm = normalizeTasks(arr);
            for (int i = 0; i < norm.length(); i++) {
                out.put(norm.get(i));
            }
            if (arr.length() < 50) {
                break;
            }
        }
        return out;
    }

    /** Blocking variant, used by the background watcher (broadcast receiver thread). */
    static JSONArray listTasksBlocking(String server, String token, long projectId, boolean includeDone) throws Exception {
        String filter = "project_id = " + projectId + (includeDone ? "" : " && done = false");
        String url = base(server) + "/api/v1/tasks?filter="
                + URLEncoder.encode(filter, "UTF-8")
                + "&per_page=50&sort_by=created&order_by=desc";
        String[] r = call("GET", url, token, null);
        int code = Integer.parseInt(r[0]);
        if (code != 200) {
            throw new IllegalStateException("HTTP " + code + " " + abbrev(r[1]));
        }
        return normalizeTasks(new JSONArray(r[1]));
    }

    /** Update a task: POST /api/v1/tasks/{id} with a partial body. */
    static void updateTask(final String server, final String token, final long taskId,
                           final JSONObject body, final Cb<Void> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String[] r = call("POST", base(server) + "/api/v1/tasks/" + taskId, token, body.toString());
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(null);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /** Unfinished tasks of a project (filter: project_id = X && done = false), newest first. */
    static void listTasks(final String server, final String token, final long projectId, final boolean includeDone, final Cb<JSONArray> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final JSONArray fout = listTasksBlocking(server, token, projectId, includeDone);
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.ok(fout);
                        }
                    });
                } catch (final Exception e) {
                    final String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(msg);
                        }
                    });
                }
            }
        }).start();
    }

    /** Mark a task done: POST /api/v1/tasks/{id} with {"done": true}. */
    static void setTaskDone(final String server, final String token, final long taskId, final Cb<Void> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("done", true);
                    String[] r = call("POST", base(server) + "/api/v1/tasks/" + taskId, token, body.toString());
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(null);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    static void listProjects(final String server, final String token, final Cb<JSONArray> cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String url = base(server) + "/api/v1/projects?per_page=200";
                    String[] r = call("GET", url, token, null);
                    int code = Integer.parseInt(r[0]);
                    if (code == 200) {
                        JSONArray arr = new JSONArray(r[1]);
                        JSONArray out = new JSONArray();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject p = arr.optJSONObject(i);
                            if (p == null || p.optBoolean("is_archived", false)) {
                                continue;
                            }
                            JSONObject o = new JSONObject();
                            o.put("id", p.optLong("id"));
                            o.put("title", p.optString("title"));
                            out.put(o);
                        }
                        final JSONArray fout = out;
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.ok(fout);
                            }
                        });
                    } else {
                        final String err = "HTTP " + code + " " + abbrev(r[1]);
                        MAIN.post(new Runnable() {
                            public void run() {
                                cb.fail(err);
                            }
                        });
                    }
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }
}
