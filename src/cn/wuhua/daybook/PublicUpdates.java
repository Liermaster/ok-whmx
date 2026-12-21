package cn.wuhua.daybook;

import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.text.Html;
import java.io.*;
import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

public final class PublicUpdates extends JobService {
  static final String OFFICIAL = "https://www.sina.cn/media/7367174765",
      API = "https://wiki.biligame.com/whmx/api.php";
  static final long HALF_DAY = 12 * 60 * 60 * 1000L;
  static final ExecutorService executor = Executors.newSingleThreadExecutor();
  static volatile boolean busy;

  static void schedule(Context c) {
    JobScheduler js = c.getSystemService(JobScheduler.class);
    if (js.getPendingJob(161) == null)
      js.schedule(
          new JobInfo.Builder(161, new ComponentName(c, PublicUpdates.class))
              .setPeriodic(HALF_DAY)
              .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
              .setPersisted(true)
              .build());
  }

  @Override
  public boolean onStartJob(JobParameters p) {
    check(this, false, () -> jobFinished(p, false));
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters p) {
    return true;
  }

  static synchronized void check(Context c, boolean force, Runnable done) {
    Context app = c.getApplicationContext();
    Store s = new Store(app);
    long now = System.currentTimeMillis(), last = GameData.prefs(s).getLong("attempt", 0);
    long delay = GameData.prefs(s).getBoolean("retry", false) ? 30 * 60 * 1000L : HALF_DAY;
    if (busy || !force && now >= last && now - last < delay) {
      if (done != null) done.run();
      return;
    }
    busy = true;
    executor.execute(
        () -> {
          try {
            sync(s);
          } catch (Exception e) {
            GameData.prefs(s)
                .edit()
                .putString("webStatus", "更新失败，已保留上次资料")
                .putBoolean("retry", true)
                .apply();
          } finally {
            busy = false;
            if (done != null) new android.os.Handler(app.getMainLooper()).post(done);
          }
        });
  }

  static String get(String address) throws Exception {
    HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection();
    h.setConnectTimeout(9500);
    h.setReadTimeout(16000);
    h.setInstanceFollowRedirects(false);
    h.setRequestProperty("User-Agent", "WuhuaDaybook/1.6.2 (Android)");
    try {
      if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
      try (InputStream in = h.getInputStream();
          ByteArrayOutputStream out = new ByteArrayOutputStream()) {
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) != -1) {
          if (out.size() + n > 4 * 1024 * 1024) throw new IOException("资料页过大");
          out.write(b, 0, n);
        }
        return out.toString("UTF-8");
      }
    } finally {
      h.disconnect();
    }
  }

  static JSONObject wiki(String... fields) throws Exception {
    Uri.Builder b =
        Uri.parse(API)
            .buildUpon()
            .appendQueryParameter("format", "json")
            .appendQueryParameter("formatversion", "2");
    for (int i = 0; i < fields.length; i += 2) b.appendQueryParameter(fields[i], fields[i + 1]);
    JSONObject reply = new JSONObject(get(b.build().toString()));
    if (!reply.has("query")) throw new IOException("图鉴暂不可用");
    return reply;
  }

  static String clean(String s) {
    return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00a0', ' ').trim();
  }

  static String match(String pattern, String s) {
    Matcher m = Pattern.compile(pattern, Pattern.DOTALL).matcher(s);
    return m.find() ? m.group(1).trim() : "";
  }

  static boolean name(String s) {
    return s.matches("[\\p{IsHan}A-Za-z0-9·《》]{2,22}")
        && !s.matches(".*(?:未知|待补|点击|活动时间|示例|敬请期待).*");
  }

  static final ZoneOffset CHINA = ZoneOffset.ofHours(8);
  static final Pattern RANGE =
      Pattern.compile(
          "(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2})[:：](\\d{2})\\s*[~～至—–\\-]\\s*(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2})[:：](\\d{2})");

  static JSONObject period(String name, String text, LocalDate reference, String source)
      throws JSONException {
    Matcher m = RANGE.matcher(text);
    if (!m.find() || !name(name)) return null;
    try {
      int[] v = new int[8];
      for (int i = 0; i < 8; i++) v[i] = Integer.parseInt(m.group(i + 1));
      int y = reference.getYear();
      LocalDateTime a = LocalDateTime.of(y, v[0], v[1], v[2], v[3]);
      if (a.toLocalDate().isBefore(reference.minusMonths(6))) a = a.plusYears(1);
      else if (a.toLocalDate().isAfter(reference.plusMonths(6))) a = a.minusYears(1);
      LocalDateTime b = LocalDateTime.of(a.getYear(), v[4], v[5], v[6], v[7]);
      if (b.isBefore(a) && v[4] < v[0]) b = b.plusYears(1);
      if (v[7] == 59) b = b.plusMinutes(1);
      if (!b.isAfter(a) || b.isAfter(a.plusMonths(6))) return null;
      return new JSONObject()
          .put("name", name)
          .put("source", source)
          .put("startsAt", a.toInstant(CHINA).toString())
          .put("endsAt", b.toInstant(CHINA).toString());
    } catch (DateTimeException e) {
      return null;
    }
  }

  static void official(String html, JSONObject events, Set<String> names, Instant now)
      throws Exception {
    if (!html.contains("物华弥新的微博") || !html.contains("class=\"post-link\""))
      throw new IOException("公告页面格式变更");
    Matcher posts =
        Pattern.compile(
                "<a class=\"post-link\""
                    + " href=\"(/news/detail/[0-9]+\\.html)\"[^>]*>\\s*<article\\b(.*?)</article>",
                Pattern.DOTALL)
            .matcher(html);
    int count = 0;
    Set<String> newest = new HashSet<>();
    while (posts.find()) {
      String post = posts.group(2);
      if (!post.contains("class=\"uname\">物华弥新<")) continue;
      count++;
      String date = match("class=\"time\">(\\d{4}-\\d{2}-\\d{2})", post);
      String text = clean(match("class=\"post-text\">(.*?)</div>", post));
      String role =
          match("〓器者介绍〓\\s*[^｜|]{1,18}[｜|]\\s*([\\p{IsHan}A-Za-z0-9·《》]{2,22})(?=\\s|档案)", text);
      if (name(role)) names.add(role);
      String event = match("「([^」]+)」\\s*(?:主题|限时|版本)活动玩法介绍", text);
      if (event.isEmpty() || date.isEmpty() || newest.contains(event)) continue;
      JSONObject row =
          period(event, text, LocalDate.parse(date), "https://www.sina.cn" + posts.group(1));
      if (row != null) {
        newest.add(event);
        if (Instant.parse(row.getString("endsAt")).isAfter(now) || events.has(event))
          events.put(event, row);
      }
    }
    if (count == 0) throw new IOException("未识别到官方动态");
  }

  static Set<String> roles() throws Exception {
    Set<String> result = new LinkedHashSet<>();
    int offset = 0;
    do {
      JSONObject reply =
          wiki("action", "ask", "query", "[[分类:器者]]|?器者名称|?稀有度|limit=500|offset=" + offset);
      JSONObject rows = reply.getJSONObject("query").getJSONObject("results");
      for (Iterator<String> it = rows.keys(); it.hasNext(); ) {
        JSONObject row = rows.getJSONObject(it.next()).getJSONObject("printouts");
        String n = row.getJSONArray("器者名称").optString(0),
            grade = row.getJSONArray("稀有度").optString(0);
        if (name(n) && grade.matches("(?:限·|引介·)?特出|优异|新生")) result.add(n);
      }
      int next = reply.optInt("query-continue-offset", -1);
      if (next <= offset) break;
      offset = next;
    } while (offset < 10000);
    if (result.isEmpty()) throw new IOException("器者图鉴为空");
    return result;
  }

  static Map<String, String> teaFields(String raw, String who) {
    Map<String, String> fields = new HashMap<>();
    String visible = raw.replaceAll("(?s)<!--.*?-->", "");
    if (!visible.matches("(?s).*\\{\\{\\s*品茗\\s*\\|.*")) return fields;
    Matcher m = Pattern.compile("(?m)^\\s*\\|([^=|\\n]+)=([^|\\n]*)").matcher(visible);
    while (m.find()) fields.put(m.group(1).trim(), m.group(2).trim());
    if (!who.equals(fields.get("器者名称"))) fields.clear();
    return fields;
  }

  static JSONArray teaLeaves(Map<String, String> fields, Set<String> leaves) {
    Set<String> result = new LinkedHashSet<>();
    for (int i = 1; i <= 3; i++) {
      String leaf = fields.get("茶叶" + i);
      if (leaves.contains(leaf)) result.add(leaf);
    }
    return new JSONArray(result);
  }

  static JSONObject tea(String raw, String who, Set<String> leaves) throws Exception {
    Map<String, String> fields = teaFields(raw, who);
    return tea(fields, who, teaLeaves(fields, leaves));
  }

  static JSONObject tea(Map<String, String> fields, String who, JSONArray ts) throws Exception {
    if (fields.isEmpty() || ts.length() == 0) return null;
    JSONObject row =
        Discovery.emptyPerson(who, "https://wiki.biligame.com/whmx/品茗/" + who).put("teas", ts);
    JSONArray topics = row.getJSONArray("topics"), branches = row.getJSONArray("branches");
    for (int i = 1; i <= 4; i++) {
      String t = fields.get("相知对话0" + i);
      if (!answer(t)) return null;
      topics.put(t);
    }
    for (int i = 1; i <= 2; i++) {
      String q = fields.get("契合" + i + "标题"), a = fields.get("契合" + i + "对话1");
      if (!answer(q) || !answer(a)) return null;
      branches.put(new JSONArray().put(q).put(a));
    }
    return ts.length() > 0 ? row : null;
  }

  static boolean answer(String s) {
    return s != null
        && !s.isEmpty()
        && s.length() <= 140
        && !s.matches(".*(?:待补|待填|未知|暂无|[<>{}|]).*");
  }

  static final class Pages {
    private final Set<String> seen=new HashSet<>();
    void visit(String cursor)throws IOException{
      if(seen.size()>=32||!seen.add(cursor))throw new IOException("资料分页重复或超过 32 页，保留原数据");
    }
  }

  static void teas(
      JSONObject people,
      JSONObject revs,
      Set<String> known,
      JSONObject base,
      JSONObject preferred,
      JSONObject notes)
      throws Exception {
    Set<String> leaves = new HashSet<>();
    Map<String, JSONObject> builtin = new HashMap<>();
    JSONArray old = base.getJSONArray("tea");
    for (int i = 0; i < old.length(); i++) {
      JSONObject p = old.getJSONObject(i);
      builtin.put(p.getString("name"), p);
      JSONArray a = p.getJSONArray("teas");
      for (int j = 0; j < a.length(); j++) leaves.add(a.getString(j));
    }
    ArrayList<String> changed = new ArrayList<>();
    String cursor = "";
    Pages progress=new Pages();
    do {
      progress.visit(cursor);
      List<String> args =
          new ArrayList<>(
              Arrays.asList(
                  "action",
                  "query",
                  "generator",
                  "allpages",
                  "gapprefix",
                  "品茗/",
                  "gaplimit",
                  "500",
                  "prop",
                  "info"));
      if (!cursor.isEmpty()) {
        args.add("gapcontinue");
        args.add(cursor);
      }
      JSONObject reply = wiki(args.toArray(new String[0]));
      JSONArray pages = reply.getJSONObject("query").getJSONArray("pages");
      for (int i = 0; i < pages.length(); i++) {
        JSONObject page = pages.getJSONObject(i);
        String title = page.getString("title");
        if (title.startsWith("品茗/")
            && known.contains(title.substring(3))
            && (revs.optInt(title) != page.getInt("lastrevid")
                || notes.has(title.substring(3)) && !preferred.has(title.substring(3))))
          changed.add(title);
      }
      cursor =
          reply.has("continue") ? reply.getJSONObject("continue").optString("gapcontinue") : "";
    } while (!cursor.isEmpty());
    for (int i = 0; i < changed.size(); i += 24) {
      String titles = String.join("|", changed.subList(i, Math.min(i + 24, changed.size())));
      JSONArray docs =
          wiki(
                  "action",
                  "query",
                  "titles",
                  titles,
                  "prop",
                  "revisions",
                  "rvslots",
                  "main",
                  "rvprop",
                  "content|ids")
              .getJSONObject("query")
              .getJSONArray("pages");
      for (int j = 0; j < docs.length(); j++) {
        JSONObject doc = docs.getJSONObject(j);
        if (!doc.has("revisions")) continue;
        JSONObject rv = doc.getJSONArray("revisions").getJSONObject(0);
        String title = doc.getString("title"), who = title.substring(3);
        String raw = rv.getJSONObject("slots").getJSONObject("main").getString("content");
        Map<String, String> fields = teaFields(raw, who);
        JSONArray ts = teaLeaves(fields, leaves);
        JSONObject p = tea(fields, who, ts);
        if (!fields.isEmpty() && (ts.length() > 0 || !preferred.has(who))) preferred.put(who, ts);
        if (p != null) {
          JSONObject b = builtin.get(who);
          if (b != null && !b.optString("extra").isEmpty()) {
            JSONArray teas = b.getJSONArray("teas");
            for (int k = 0; k < teas.length(); k++)
              if (!GameData.offers(p, teas.getString(k)))
                p.getJSONArray("teas").put(teas.getString(k));
          }
          people.put(who, p);
        }
        revs.put(title, rv.getInt("revid"));
      }
    }
  }

  static void sync(Store s) throws Exception {
    JSONObject data = Discovery.layer(s, "web"),
        events = Discovery.group(data, "events"),
        people = Discovery.group(data, "characters");
    JSONObject base = s.asset("catalog.json");
    Set<String> roster = new LinkedHashSet<>(), baseNames = new HashSet<>();
    JSONArray initial = base.getJSONArray("tea");
    for (int i = 0; i < initial.length(); i++)
      baseNames.add(initial.getJSONObject(i).getString("name"));
    List<String> issues = new ArrayList<>();
    Instant now = Instant.now();
    int successes = 0;
    try {
      official(get(OFFICIAL), events, roster, now);
      successes++;
    } catch (Exception e) {
      android.util.Log.w(
          "DAYBOOK_DATA", "官方公告: " + e.getClass().getSimpleName() + " " + e.getMessage());
      issues.add("官方公告");
    }
    try {
      roster.addAll(roles());
      successes++;
    } catch (Exception e) {
      android.util.Log.w(
          "DAYBOOK_DATA", "器者图鉴: " + e.getClass().getSimpleName() + " " + e.getMessage());
      issues.add("器者图鉴");
    }
    for (String n : roster)
      if (!baseNames.contains(n) && !people.has(n))
        people.put(n, Discovery.emptyPerson(n, "公开器者资料"));
    roster.addAll(baseNames);
    for (Iterator<String> it = people.keys(); it.hasNext(); ) roster.add(it.next());
    for (JSONObject observed : GameData.entries(Discovery.layer(s, "seen"), "characters"))
      roster.add(observed.getString("name"));
    try {
      JSONObject notes = Discovery.layer(s, "teaNotes");
      for (Iterator<String> it = notes.keys(); it.hasNext(); ) roster.add(it.next());
      teas(
          people,
          Discovery.group(data, "teaRevisions"),
          roster,
          base,
          Discovery.group(data, "preferredTeas"),
          notes);
      successes++;
    } catch (Exception e) {
      android.util.Log.w(
          "DAYBOOK_DATA", "品茗资料: " + e.getClass().getSimpleName() + " " + e.getMessage());
      issues.add("品茗资料");
    }
    int nodes=0;
    try {
      nodes=GrowthData.sync(s,roster);
      successes++;
    } catch(Exception e) {
      issues.add("考核材料");
      android.util.Log.w("DAYBOOK_DATA","考核资料更新失败 "+e.getClass().getSimpleName());
    }
    long time = System.currentTimeMillis();
    String status = issues.isEmpty() ? "已核对公告、器者、品茗和培养资料 · 新增 "+nodes+" 个材料节点" : "暂未读到" + String.join("、", issues);
    android.content.SharedPreferences.Editor edit =
        GameData.prefs(s)
            .edit()
            .putLong("attempt", time)
            .putString("webStatus", status)
            .putBoolean("retry", !issues.isEmpty());
    if (successes > 0) edit.putString("web", data.toString()).putLong("changed", time);
    edit.commit();
    android.util.Log.i("DAYBOOK_DATA", status);
  }
}
