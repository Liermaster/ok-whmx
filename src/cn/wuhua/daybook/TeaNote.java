package cn.wuhua.daybook;

import org.json.*;

final class TeaNote {
  static JSONObject create(String name, String topicText, String branchText, String leaf)
      throws Exception {
    if (!PublicUpdates.name(name)) throw new JSONException("请填写完整器者名");
    JSONArray topics = new JSONArray(), branches = new JSONArray();
    for (String line : topicText.split("\\r?\\n")) {
      String t = line.trim();
      if (t.isEmpty()) continue;
      if (!PublicUpdates.answer(t)) throw new JSONException("请核对相知话题");
      topics.put(t);
    }
    for (String line : branchText.split("\\r?\\n")) {
      if (line.trim().isEmpty()) continue;
      String[] pair = line.trim().split("\\s*(?:→|->|=>)\\s*", -1);
      if (pair.length != 2 || !PublicUpdates.answer(pair[0]) || !PublicUpdates.answer(pair[1]))
        throw new JSONException("契合对话请按「题目 → 正确回答」填写");
      branches.put(new JSONArray().put(pair[0]).put(pair[1]));
    }
    if (topics.length() == 0 || branches.length() == 0) throw new JSONException("请填写相知话题和契合对话");
    return new JSONObject()
        .put("name", name)
        .put("topics", topics)
        .put("branches", branches)
        .put("leaf", leaf);
  }
}
