package com.willykez.fileorganizer;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Unified command parsing and execution engine.
 * Merges the former CommandParser + CommandExecutor classes.
 *
 * Usage:
 *   CommandEngine engine = new CommandEngine(context);
 *   ParseResult  parsed  = engine.interpret(userText, metadata);   // background thread
 *   ExecResult   result  = engine.execute(parsed.commandType, metadata, parsed.params);
 */
public class CommandEngine {

    private static final String TAG = "CommandEngine";
    private static final String API_KEY = "AIzaSyCdT1xx1Lq8DJLqK8DsGwkXaSxIuOuBi_0";
    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=" + API_KEY;

    private final Context context;
    private final Gson gson;
    private boolean aiDisabled = false; // set true after quota errors

    public CommandEngine(Context context) {
        this.context = context;
        this.gson = FileOrganizerApp.gson;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Inner result classes
    // ═══════════════════════════════════════════════════════════════════════

    /** Result of parsing a natural-language command. */
    public static class ParseResult {
        public final CommandType commandType;
        public final Map<String, Object> params;

        ParseResult(String command, Map<String, Object> params) {
            this.params = params != null ? params : new HashMap<>();
            CommandType ct = CommandType.UNKNOWN;
            try { ct = CommandType.valueOf(command.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException ignored) {}
            this.commandType = ct;
        }
    }

    /** Result of executing a command. */
    public static class ExecResult {
        public int  filesAffected = 0;
        public long bytesFreed    = 0;
        public long bytesMoved    = 0;
        public boolean success    = true;
        public final List<String> log = new ArrayList<>();

        void addLog(String msg) { log.add(msg); }

        void trackDelete(long size) { filesAffected++; bytesFreed += size; }
        void trackMove  (long size) { filesAffected++; bytesMoved += size; }

        public String summary() {
            if (!success) return "Operation failed – see log for details.";
            StringBuilder sb = new StringBuilder();
            sb.append(filesAffected).append(" item").append(filesAffected == 1 ? "" : "s");
            if (bytesFreed > 0) sb.append(" • freed ").append(AppUtil.formatSize(bytesFreed));
            if (bytesMoved > 0) sb.append(" • moved ").append(AppUtil.formatSize(bytesMoved));
            return sb.toString();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Parsing (natural language → CommandType)
    // ═══════════════════════════════════════════════════════════════════════

    public ParseResult interpret(String userInput, List<FileModel> metadata) {
        ParseResult offline = matchOffline(userInput);
        if (offline != null && offline.commandType != CommandType.UNKNOWN) return offline;

        if (!aiDisabled && AppUtil.isConnected(context)) {
            try {
                return interpretWithAI(userInput, metadata);
            } catch (Exception e) {
                Log.w(TAG, "Gemini API failed: " + e.getMessage());
                aiDisabled = true;
            }
        }
        return offline != null ? offline : new ParseResult("UNKNOWN", new HashMap<>());
    }

    private ParseResult matchOffline(String raw) {
        String s = raw.toLowerCase(Locale.ROOT).trim();

        // ORGANIZE
        if (any(s,"organize by type","sort by type","group by type","panga kwa aina"))        return pr("ORGANIZE_BY_TYPE");
        if (any(s,"organize by date","sort by date","group by date","panga kwa tarehe"))       return pr("ORGANIZE_BY_DATE");
        if (any(s,"organize downloads","downloads by date","panga downloads"))                  return pr("ORGANIZE_DOWNLOADS_BY_DATE");
        if (any(s,"media by source","group media","camera whatsapp","panga media"))             return pr("ORGANIZE_MEDIA_BY_SOURCE");
        if (any(s,"code projects","organize projects","programming projects","panga miradi"))   return pr("ORGANIZE_CODE_PROJECTS");
        if (any(s,"screen recordings","screen recording"))                                      return pr("ORGANIZE_SCREEN_RECORDINGS");

        // MOVE
        if (any(s,"move screenshots","screenshots","hamisha screenshots","picha za skrini"))   return pr("MOVE_SCREENSHOTS");
        if (any(s,"whatsapp images","whatsapp picha","whatsapp photos"))                       return pr("MOVE_WHATSAPP_IMAGES");
        if (any(s,"whatsapp videos","whatsapp video","hamisha video za whatsapp"))             return pr("MOVE_WHATSAPP_VIDEOS");
        if (any(s,"telegram media","telegram files","telegram downloads"))                      return pr("MOVE_TELEGRAM_MEDIA");
        if (any(s,"move downloads","hamisha downloads"))                                        return pr("MOVE_DOWNLOADS");
        if (any(s,"large files","files over 50","big files","faili kubwa","move large"))       return pr("MOVE_LARGE_FILES");
        if (any(s,"old files","unused files","faili za zamani","over 180 days"))               return pr("MOVE_OLD_FILES");
        if (any(s,"move audio","audio files","music files","sauti","nyimbo"))                  return pr("MOVE_AUDIO");
        if (any(s,"move videos","all videos","video files","hamisha video"))                   return pr("MOVE_VIDEOS");
        if (any(s,"move documents","documents","nyaraka"))                                      return pr("MOVE_DOCUMENTS");
        if (any(s,"move images","all images","photos","hamisha picha"))                        return pr("MOVE_IMAGES");
        if (any(s,"move media to sd","sd card","hamisha kwa sd"))                              return pr("MOVE_MEDIA_TO_SDCARD");
        if (any(s,"camera to sd","dcim to sd","camera roll sd"))                               return pr("MOVE_CAMERA_TO_SDCARD");
        if (any(s,"large videos sd","offload videos","videos over 500"))                       return pr("OFFLOAD_LARGE_VIDEOS");
        if (any(s,"archives external","zip external","rar sd card"))                           return pr("MOVE_ARCHIVES_TO_EXTERNAL");

        // DELETE / CLEANUP
        if (any(s,"delete duplicates","duplicate files","remove duplicates","find duplicates","marudio")) return pr("DELETE_DUPLICATES");
        if (any(s,"empty folders","delete empty","remove empty folders","folda tupu"))         return pr("DELETE_EMPTY_FOLDERS");
        if (any(s,"cache","delete cache","clear cache","futa kache"))                          return pr("DELETE_CACHE");
        if (any(s,"delete apk","apk files","remove apk","installers"))                         return pr("DELETE_APKS");
        if (any(s,"thumbnails","delete thumbnails","clear thumbnails"))                        return pr("DELETE_THUMBNAILS");
        if (any(s,"temp files","temporary files","tmp files","futa temp"))                     return pr("DELETE_TEMP_FILES");
        if (any(s,"crash logs","error logs","logcat","crash reports"))                         return pr("DELETE_CRASH_LOGS");
        if (any(s,"unused apks","delete unused apk"))                                          return pr("DELETE_UNUSED_APKS");

        // SOCIAL
        if (any(s,"whatsapp sent","clean whatsapp","whatsapp junk"))                           return pr("CLEAN_WHATSAPP_SENT_JUNK");
        if (any(s,"tiktok cache","clean tiktok"))                                              return pr("CLEAN_TIKTOK_CACHE");
        if (any(s,"instagram cache","clean instagram","reels cache"))                          return pr("CLEAN_INSTAGRAM_CACHE");

        // DEVELOPER
        if (any(s,"gradle cache","clean gradle",".gradle"))                                    return pr("CLEAN_GRADLE_CACHE");
        if (any(s,"node_modules","node modules","npm cache"))                                  return pr("REMOVE_NODE_MODULES");
        if (any(s,"build outputs","build folders","/build","/dist"))                           return pr("CLEAN_BUILD_OUTPUTS");

        // ANALYSIS
        if (any(s,"largest files","biggest files","top files","find large","faili kubwa zaidi")) return pr("FIND_LARGEST_FILES");
        if (any(s,"unused files","find unused","not accessed"))                                return pr("FIND_UNUSED_FILES");
        if (any(s,"storage usage","analyze storage","storage breakdown","uchambuzi"))          return pr("ANALYZE_STORAGE_USAGE");

        // AUTOMATION
        if (any(s,"daily organize","auto organize","schedule organize"))                       return pr("AUTO_ORGANIZE_DAILY");
        if (any(s,"nightly cleanup","auto cleanup","usafishaji usiku"))                        return pr("NIGHTLY_CLEANUP");

        return pr("UNKNOWN");
    }

    private static ParseResult pr(String cmd) { return new ParseResult(cmd, new HashMap<>()); }

    private static boolean any(String input, String... keywords) {
        for (String kw : keywords) if (input.contains(kw)) return true;
        return false;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // AI parsing (Gemini)
    // ═══════════════════════════════════════════════════════════════════════

    private ParseResult interpretWithAI(String userCommand, List<FileModel> metadata) throws Exception {
        StringBuilder cmdList = new StringBuilder();
        for (CommandType cmd : CommandType.values()) {
            cmdList.append(String.format("- %s: %s\n", cmd.name(), cmd.description));
        }
        String summary = buildSummary(metadata);
        String prompt  =
                "You are an AI file organizer for Android.\n\nAVAILABLE COMMANDS:\n" + cmdList +
                "\nFILE SYSTEM:\n" + summary +
                "\n\nUSER: " + userCommand +
                "\n\nRespond ONLY with JSON: {\"command\":\"CMD_NAME\",\"params\":{}}";

        String json = callGemini(prompt);
        return parseAiJson(json);
    }

    private String buildSummary(List<FileModel> files) {
        long total = files.stream().filter(f -> !f.isDirectory).count();
        long size  = files.stream().mapToLong(f -> f.sizeBytes).sum();
        Map<String, Long> byCat = files.stream()
                .filter(f -> !f.isDirectory)
                .collect(Collectors.groupingBy(f -> f.category, Collectors.counting()));
        StringBuilder sb = new StringBuilder();
        sb.append("Files: ").append(total).append(", Size: ").append(AppUtil.formatSize(size)).append("\nCategories: ");
        byCat.forEach((cat, cnt) -> sb.append(cat).append(':').append(cnt).append(' '));
        return sb.toString();
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Multi-turn AI Chat API
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Sends a full conversation history to Gemini and returns the assistant's next reply.
     * Each entry: {role: "user"|"model", parts: [{text: "..."}]}
     * Prepends the system prompt as the first user/model exchange.
     */
    public String chatWithGemini(List<Map<String, Object>> conversationHistory,
                                  String deviceSummary) throws Exception {
        List<Map<String, Object>> messages = new ArrayList<>();

        // System context as a priming exchange (Gemini doesn't have a system role)
        Map<String, Object> sysUser = new LinkedHashMap<>();
        sysUser.put("role", "user");
        sysUser.put("parts", Collections.singletonList(
                Collections.singletonMap("text", buildChatSystemPrompt(deviceSummary))));
        messages.add(sysUser);

        Map<String, Object> sysModel = new LinkedHashMap<>();
        sysModel.put("role", "model");
        sysModel.put("parts", Collections.singletonList(Collections.singletonMap("text",
                "Understood. I'm your File Organizer AI assistant. I can analyze storage, " +
                "suggest commands, and help you manage your device. How can I help?")));
        messages.add(sysModel);

        // Add actual conversation
        messages.addAll(conversationHistory);

        return callGeminiMessages(messages);
    }

    private String buildChatSystemPrompt(String deviceSummary) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the AI assistant built into 'File Organizer AI', an Android app.\n\n");
        sb.append("DEVICE STATUS:\n").append(deviceSummary).append("\n\n");
        sb.append("AVAILABLE EXECUTABLE COMMANDS (you can suggest these):\n");
        for (CommandType cmd : CommandType.values()) {
            if (cmd == CommandType.UNKNOWN) continue;
            sb.append(String.format("  %-35s — %s\n", cmd.name(), cmd.description));
        }
        sb.append("\nRESPONSE RULES:\n");
        sb.append("1. Be concise and actionable. Avoid filler phrases.\n");
        sb.append("2. Wrap ALL code in triple-backticks with a language tag: ```java\\ncode\\n```\n");
        sb.append("3. Use '- item' for bullet lists.\n");
        sb.append("4. When the user wants to organize/clean/move/delete files, suggest ONE command: append [SUGGEST:COMMAND_NAME]\n");
        sb.append("   Example: 'I can remove duplicate files for you. [SUGGEST:DELETE_DUPLICATES]'\n");
        sb.append("5. If the user asks to 'list commands' or 'what can you do', list them neatly by category.\n");
        sb.append("6. Only ONE [SUGGEST:...] tag per response.\n");
        return sb.toString();
    }

    /** Calls Gemini with a pre-built messages array (supports both single-turn and multi-turn). */
    private String callGeminiMessages(List<Map<String, Object>> messages) throws Exception {
        URL url = new URL(API_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(30_000);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", messages);
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("temperature", 0.7);
        cfg.put("maxOutputTokens", 1024);
        body.put("generationConfig", cfg);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(gson.toJson(body).getBytes("utf-8"));
        }
        if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(conn.getInputStream(), "utf-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return extractGeminiText(sb.toString());
        }
    }

    private String callGemini(String prompt) throws Exception {
        URL url = new URL(API_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(15_000);

        Map<String, Object> body = new LinkedHashMap<>();
        Map<String, Object> content = new LinkedHashMap<>();
        Map<String, String> part = Collections.singletonMap("text", prompt);
        content.put("parts", Collections.singletonList(part));
        body.put("contents", Collections.singletonList(content));
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("temperature", 0.1); cfg.put("topP", 0.8); cfg.put("topK", 10);
        body.put("generationConfig", cfg);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(gson.toJson(body).getBytes("utf-8"));
        }
        if (conn.getResponseCode() != 200) {
            throw new IOException("Gemini HTTP " + conn.getResponseCode());
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "utf-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return extractGeminiText(sb.toString());
        }
    }

    @SuppressWarnings("unchecked")
    private String extractGeminiText(String json) {
        try {
            Map<String, Object> map = gson.fromJson(json, Map.class);
            List<Map<String,Object>> candidates = (List<Map<String,Object>>) map.get("candidates");
            Map<String,Object> content = (Map<String,Object>) candidates.get(0).get("content");
            List<Map<String,Object>> parts = (List<Map<String,Object>>) content.get("parts");
            String text = (String) parts.get(0).get("text");
            return text.replaceAll("```json\\s*","").replaceAll("```\\s*","").trim();
        } catch (Exception e) { return "{\"command\":\"UNKNOWN\",\"params\":{}}"; }
    }

    @SuppressWarnings("unchecked")
    private ParseResult parseAiJson(String json) {
        try {
            Map<String, Object> map = gson.fromJson(json, Map.class);
            String cmd = (String) map.get("command");
            Map<String,Object> params = (Map<String,Object>) map.get("params");
            return new ParseResult(cmd != null ? cmd : "UNKNOWN", params);
        } catch (Exception e) {
            return pr("UNKNOWN");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Dry-run: build ActionPlan without touching the filesystem
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Produces an {@link ActionPlan} describing what the command *would* do.
     * No filesystem operations are performed. Run on a background thread.
     */
    public ActionPlan buildPlan(CommandType command, List<FileModel> files) {
        ActionPlan plan = new ActionPlan(command);
        switch (command) {
            case ORGANIZE_BY_TYPE:
                planOrganizeByType(files, plan); break;
            case ORGANIZE_BY_DATE:
                planOrganizeByDate(files, plan); break;
            case ORGANIZE_MEDIA_BY_SOURCE:
                planOrganizeMediaBySource(files, plan); break;
            case MOVE_SCREENSHOTS:
                planMoveBySubCategory(files, "SCREENSHOT", "Screenshots", plan); break;
            case MOVE_WHATSAPP_IMAGES:
                planMoveBySubCategory(files, "WHATSAPP_IMAGE", "WhatsApp/Images", plan); break;
            case MOVE_WHATSAPP_VIDEOS:
                planMoveBySubCategory(files, "WHATSAPP_VIDEO", "WhatsApp/Videos", plan); break;
            case MOVE_TELEGRAM_MEDIA:
                planMoveBySubCategory(files, "TELEGRAM", "Telegram", plan); break;
            case MOVE_AUDIO:
                planMoveByCategory(files, "AUDIO", "Audio", plan); break;
            case MOVE_VIDEOS:
                planMoveByCategory(files, "VIDEO", "Videos", plan); break;
            case MOVE_DOCUMENTS:
                planMoveByCategory(files, "DOCUMENT", "Documents", plan); break;
            case MOVE_IMAGES:
                planMoveByCategory(files, "IMAGE", "Images", plan); break;
            case MOVE_LARGE_FILES:
                planMoveLargeFiles(files, 50L * 1024 * 1024, plan); break;
            case MOVE_OLD_FILES:
                planMoveOldFiles(files, 180, plan); break;
            case DELETE_DUPLICATES:
                planDeleteDuplicates(files, plan); break;
            case DELETE_CACHE:
                planDeleteByCategory(files, "TEMP", plan); break;
            case DELETE_APKS:
                planDeleteByCategory(files, "APK", plan); break;
            case DELETE_TEMP_FILES:
                planDeleteTempFiles(files, plan); break;
            case CLEAN_WHATSAPP_SENT_JUNK:
                planMoveBySubCategory(files, "WHATSAPP_SENT", "WhatsApp/Sent", plan); break;
            default:
                // Commands without a plan (analysis-only, root, etc.) produce empty plans.
                break;
        }
        return plan;
    }

    // ── Plan helpers ─────────────────────────────────────────────────────────

    private void planOrganizeByType(List<FileModel> files, ActionPlan plan) {
        java.io.File root = organizedRoot("ByType");
        for (FileModel m : files) {
            if (m.isDirectory || "FOLDER".equals(m.category)) continue;
            java.io.File dest = new java.io.File(new java.io.File(root, m.category), m.name);
            plan.addMove(m.absolutePath, dest.getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planOrganizeByDate(List<FileModel> files, ActionPlan plan) {
        java.io.File root = organizedRoot("ByDate");
        Calendar cal = Calendar.getInstance();
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            cal.setTimeInMillis(m.lastModified);
            String folder = cal.get(Calendar.YEAR) + "/" + String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1);
            java.io.File dest = new java.io.File(new java.io.File(root, folder), m.name);
            plan.addMove(m.absolutePath, dest.getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planOrganizeMediaBySource(List<FileModel> files, ActionPlan plan) {
        java.io.File root = organizedRoot("MediaBySource");
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            String folder = null;
            if ("IMAGE".equals(m.category) || "VIDEO".equals(m.category)) {
                if ("SCREENSHOT".equals(m.subCategory))                                     folder = "Screenshots";
                else if ("CAMERA".equals(m.subCategory))                                    folder = "Camera";
                else if (m.subCategory != null && m.subCategory.startsWith("WHATSAPP"))    folder = "WhatsApp";
                else if ("TELEGRAM".equals(m.subCategory))                                  folder = "Telegram";
                else                                                                        folder = "Other";
            }
            if (folder == null) continue;
            java.io.File dest = new java.io.File(new java.io.File(root, folder), m.name);
            plan.addMove(m.absolutePath, dest.getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planMoveBySubCategory(List<FileModel> files, String subCat, String destFolder, ActionPlan plan) {
        java.io.File destDir = new java.io.File(organizedRoot(null), destFolder);
        for (FileModel m : files) {
            if (!m.isDirectory && subCat.equals(m.subCategory))
                plan.addMove(m.absolutePath, new java.io.File(destDir, m.name).getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planMoveByCategory(List<FileModel> files, String category, String folder, ActionPlan plan) {
        java.io.File destDir = new java.io.File(organizedRoot(null), folder);
        for (FileModel m : files) {
            if (!m.isDirectory && category.equals(m.category))
                plan.addMove(m.absolutePath, new java.io.File(destDir, m.name).getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planMoveLargeFiles(List<FileModel> files, long threshold, ActionPlan plan) {
        java.io.File destDir = new java.io.File(organizedRoot(null), "LargeFiles");
        for (FileModel m : files) {
            if (!m.isDirectory && m.sizeBytes >= threshold)
                plan.addMove(m.absolutePath, new java.io.File(destDir, m.name).getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planMoveOldFiles(List<FileModel> files, int daysOld, ActionPlan plan) {
        long threshold = System.currentTimeMillis() - (long) daysOld * 24 * 60 * 60 * 1000;
        java.io.File destDir = new java.io.File(organizedRoot(null), "OldFiles");
        for (FileModel m : files) {
            if (!m.isDirectory && m.lastModified < threshold)
                plan.addMove(m.absolutePath, new java.io.File(destDir, m.name).getAbsolutePath(), m.sizeBytes);
        }
    }

    private void planDeleteByCategory(List<FileModel> files, String category, ActionPlan plan) {
        for (FileModel m : files) {
            if (!m.isDirectory && category.equals(m.category))
                plan.addDelete(m.absolutePath, m.sizeBytes);
        }
    }

    private void planDeleteTempFiles(List<FileModel> files, ActionPlan plan) {
        Set<String> tempExts = new HashSet<>(Arrays.asList("tmp", "temp", "bak", "old", "dmp"));
        for (FileModel m : files) {
            if (!m.isDirectory && tempExts.contains(m.extension))
                plan.addDelete(m.absolutePath, m.sizeBytes);
        }
    }

    private void planDeleteDuplicates(List<FileModel> files, ActionPlan plan) {
        Map<Long, List<FileModel>> bySizeMap = new LinkedHashMap<>();
        for (FileModel m : files) {
            if (!m.isDirectory && m.sizeBytes > 0)
                bySizeMap.computeIfAbsent(m.sizeBytes, k -> new ArrayList<>()).add(m);
        }
        Map<String, FileModel> seen = new LinkedHashMap<>();
        for (List<FileModel> group : bySizeMap.values()) {
            if (group.size() < 2) continue;
            for (FileModel m : group) {
                java.io.File f = new java.io.File(m.absolutePath);
                if (!f.isFile()) continue;
                String hash = AppUtil.sha256(f);
                if (hash == null) continue;
                if (seen.containsKey(hash)) {
                    plan.addDelete(m.absolutePath, m.sizeBytes);
                } else {
                    seen.put(hash, m);
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Plan execution: run a finalized ActionPlan through FileSystemRouter
    // ═══════════════════════════════════════════════════════════════════════

    public interface ProgressCallback {
        void onProgress(int done, int total, String currentFile);
    }

    /**
     * Executes an {@link ActionPlan} that the user has reviewed and confirmed.
     * Soft-deletes route through {@link FileSystemRouter#trash} so they can be undone.
     * Run on a background thread.
     */
    public ExecResult executePlan(ActionPlan plan, FileSystemRouter router, ProgressCallback cb) {
        ExecResult r = new ExecResult();
        List<ActionPlan.Op> ops = plan.included();
        for (int i = 0; i < ops.size(); i++) {
            ActionPlan.Op op = ops.get(i);
            if (cb != null) cb.onProgress(i + 1, ops.size(), op.fileName);
            switch (op.type) {
                case MOVE: {
                    java.io.File src = new java.io.File(op.srcPath);
                    java.io.File dst = AppUtil.resolveConflict(new java.io.File(op.dstPath));
                    if (router.move(src, dst)) {
                        op.dstPath = dst.getAbsolutePath(); // record actual dest for undo
                        r.trackMove(op.sizeBytes);
                        r.addLog("📦 " + op.fileName);
                    }
                    break;
                }
                case SOFT_DELETE: {
                    java.io.File src = new java.io.File(op.srcPath);
                    String trashPath = router.trash(src);
                    if (trashPath != null) {
                        op.dstPath = trashPath; // fill in for undo ledger
                        r.trackDelete(op.sizeBytes);
                        r.addLog("🗑️ " + op.fileName + " → .trash");
                    }
                    break;
                }
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Legacy dispatch (used when not going through Preview flow)
    // ═══════════════════════════════════════════════════════════════════════

    public ExecResult execute(CommandType command, List<FileModel> metadata, Map<String, Object> params) {
        switch (command) {
            // ORGANIZE
            case ORGANIZE_BY_TYPE:           return organizeByType(metadata);
            case ORGANIZE_BY_DATE:           return organizeByDate(metadata);
            case ORGANIZE_MEDIA_BY_SOURCE:   return organizeMediaBySource(metadata);
            case ORGANIZE_SCREEN_RECORDINGS: return moveBySubCategory(metadata, "SCREEN_RECORDING", "Videos/ScreenRecordings");
            case ORGANIZE_DOWNLOADS_BY_DATE: return organizeDownloadsByDate(metadata);

            // MOVE
            case MOVE_SCREENSHOTS:           return moveBySubCategory(metadata, "SCREENSHOT", "Screenshots");
            case MOVE_WHATSAPP_IMAGES:       return moveBySubCategory(metadata, "WHATSAPP_IMAGE", "WhatsApp/Images");
            case MOVE_WHATSAPP_VIDEOS:       return moveBySubCategory(metadata, "WHATSAPP_VIDEO", "WhatsApp/Videos");
            case MOVE_TELEGRAM_MEDIA:        return moveBySubCategory(metadata, "TELEGRAM", "Telegram");
            case MOVE_DOWNLOADS:             return moveBySubCategory(metadata, "DOWNLOAD", "Downloads");
            case MOVE_LARGE_FILES:           return moveLargeFiles(metadata, 50L * 1024 * 1024);
            case MOVE_OLD_FILES:             return moveOldFiles(metadata, 180);
            case MOVE_AUDIO:                 return moveByCategoryTo(metadata, "AUDIO", "Audio");
            case MOVE_VIDEOS:                return moveByCategoryTo(metadata, "VIDEO", "Videos");
            case MOVE_DOCUMENTS:             return moveByCategoryTo(metadata, "DOCUMENT", "Documents");
            case MOVE_IMAGES:                return moveByCategoryTo(metadata, "IMAGE", "Images");
            case OFFLOAD_LARGE_VIDEOS:       return moveLargeByCategory(metadata, "VIDEO", 500L * 1024 * 1024, "LargeVideos");

            // DELETE
            case DELETE_DUPLICATES:          return deleteDuplicates(metadata);
            case DELETE_EMPTY_FOLDERS:       return deleteEmptyFolders(metadata);
            case DELETE_CACHE:               return deleteCategoryFiles(metadata, "TEMP");
            case DELETE_APKS:                return deleteCategoryFiles(metadata, "APK");
            case DELETE_THUMBNAILS:          return deleteThumbnails(metadata);
            case DELETE_TEMP_FILES:          return deleteTempFiles(metadata);
            case DELETE_CRASH_LOGS:          return deleteCrashLogs(metadata);

            // SOCIAL CLEANUP
            case CLEAN_WHATSAPP_SENT_JUNK:   return cleanWhatsAppSent(metadata);
            case CLEAN_TIKTOK_CACHE:         return cleanAppData(metadata, "tiktok");
            case CLEAN_INSTAGRAM_CACHE:      return cleanAppData(metadata, "instagram");

            // DEVELOPER
            case CLEAN_GRADLE_CACHE:         return cleanByFolderName(metadata, ".gradle");
            case REMOVE_NODE_MODULES:        return cleanByFolderName(metadata, "node_modules");
            case CLEAN_BUILD_OUTPUTS:        return cleanBuildOutputs(metadata);

            // ANALYSIS
            case FIND_LARGEST_FILES:         return findLargestFiles(metadata, 25);
            case FIND_UNUSED_FILES:          return findUnusedFiles(metadata);
            case ANALYZE_STORAGE_USAGE:      return analyzeStorageUsage(metadata);

            default:
                ExecResult r = new ExecResult();
                r.success = false;
                r.addLog("⚠️ Command not yet implemented: " + command.displayName);
                return r;
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ORGANIZE commands
    // ═══════════════════════════════════════════════════════════════════════

    private ExecResult organizeByType(List<FileModel> files) {
        ExecResult r = new ExecResult();
        File root = organizedRoot("ByType");
        for (FileModel m : files) {
            if (m.isDirectory || "FOLDER".equals(m.category)) continue;
            File dest = AppUtil.resolveConflict(new File(new File(root, m.category), m.name));
            AppUtil.ensureDir(dest.getParentFile());
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("📁 " + m.name + " → " + m.category + "/");
            }
        }
        return r;
    }

    private ExecResult organizeByDate(List<FileModel> files) {
        ExecResult r = new ExecResult();
        File root = organizedRoot("ByDate");
        Calendar cal = Calendar.getInstance();
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            cal.setTimeInMillis(m.lastModified);
            String folder = cal.get(Calendar.YEAR) + "/" + String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1);
            File dest = AppUtil.resolveConflict(new File(new File(root, folder), m.name));
            AppUtil.ensureDir(dest.getParentFile());
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("📅 " + m.name + " → " + folder + "/");
            }
        }
        return r;
    }

    private ExecResult organizeDownloadsByDate(List<FileModel> files) {
        ExecResult r = new ExecResult();
        File root = organizedRoot("Downloads");
        Calendar cal = Calendar.getInstance();
        for (FileModel m : files) {
            if (m.isDirectory || !"DOWNLOAD".equals(m.subCategory)) continue;
            cal.setTimeInMillis(m.lastModified);
            String folder = cal.get(Calendar.YEAR) + "/" + String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1);
            File dest = AppUtil.resolveConflict(new File(new File(root, folder), m.name));
            AppUtil.ensureDir(dest.getParentFile());
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
            }
        }
        return r;
    }

    private ExecResult organizeMediaBySource(List<FileModel> files) {
        ExecResult r = new ExecResult();
        File root = organizedRoot("MediaBySource");
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            String folder = null;
            if ("IMAGE".equals(m.category) || "VIDEO".equals(m.category)) {
                if ("SCREENSHOT".equals(m.subCategory))         folder = "Screenshots";
                else if ("CAMERA".equals(m.subCategory))        folder = "Camera";
                else if (m.subCategory != null && m.subCategory.startsWith("WHATSAPP")) folder = "WhatsApp";
                else if ("TELEGRAM".equals(m.subCategory))      folder = "Telegram";
                else                                             folder = "Other";
            }
            if (folder == null) continue;
            File dest = AppUtil.resolveConflict(new File(new File(root, folder), m.name));
            AppUtil.ensureDir(dest.getParentFile());
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("🖼️ " + m.name + " → " + folder);
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // MOVE commands
    // ═══════════════════════════════════════════════════════════════════════

    private ExecResult moveBySubCategory(List<FileModel> files, String subCat, String destFolder) {
        ExecResult r = new ExecResult();
        File destDir = new File(organizedRoot(null), destFolder);
        AppUtil.ensureDir(destDir);
        for (FileModel m : files) {
            if (m.isDirectory || !subCat.equals(m.subCategory)) continue;
            File dest = AppUtil.resolveConflict(new File(destDir, m.name));
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) r.trackMove(m.sizeBytes);
        }
        return r;
    }

    private ExecResult moveByCategoryTo(List<FileModel> files, String category, String folderName) {
        ExecResult r = new ExecResult();
        File destDir = new File(organizedRoot(null), folderName);
        AppUtil.ensureDir(destDir);
        for (FileModel m : files) {
            if (m.isDirectory || !category.equals(m.category)) continue;
            File dest = AppUtil.resolveConflict(new File(destDir, m.name));
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("📦 " + m.name);
            }
        }
        return r;
    }

    private ExecResult moveLargeFiles(List<FileModel> files, long threshold) {
        ExecResult r = new ExecResult();
        File destDir = new File(organizedRoot(null), "LargeFiles");
        AppUtil.ensureDir(destDir);
        for (FileModel m : files) {
            if (m.isDirectory || m.sizeBytes < threshold) continue;
            File dest = AppUtil.resolveConflict(new File(destDir, m.name));
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("🐘 " + m.name + " (" + AppUtil.formatSize(m.sizeBytes) + ")");
            }
        }
        return r;
    }

    private ExecResult moveLargeByCategory(List<FileModel> files, String category, long threshold, String folder) {
        ExecResult r = new ExecResult();
        File destDir = new File(organizedRoot(null), folder);
        AppUtil.ensureDir(destDir);
        for (FileModel m : files) {
            if (m.isDirectory || !category.equals(m.category) || m.sizeBytes < threshold) continue;
            File dest = AppUtil.resolveConflict(new File(destDir, m.name));
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) r.trackMove(m.sizeBytes);
        }
        return r;
    }

    private ExecResult moveOldFiles(List<FileModel> files, int daysOld) {
        ExecResult r = new ExecResult();
        long threshold = System.currentTimeMillis() - (long) daysOld * 24 * 60 * 60 * 1000;
        File destDir = new File(organizedRoot(null), "OldFiles");
        AppUtil.ensureDir(destDir);
        for (FileModel m : files) {
            if (m.isDirectory || m.lastModified > threshold) continue;
            File dest = AppUtil.resolveConflict(new File(destDir, m.name));
            if (AppUtil.moveFile(new File(m.absolutePath), dest)) {
                r.trackMove(m.sizeBytes);
                r.addLog("🕰️ " + m.name);
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DELETE / CLEANUP commands
    // ═══════════════════════════════════════════════════════════════════════

    private ExecResult deleteDuplicates(List<FileModel> files) {
        ExecResult r = new ExecResult();
        // Step 1: group files by size (fast pre-filter)
        Map<Long, List<FileModel>> bySizeMap = new LinkedHashMap<>();
        for (FileModel m : files) {
            if (m.isDirectory || m.sizeBytes == 0) continue;
            bySizeMap.computeIfAbsent(m.sizeBytes, k -> new ArrayList<>()).add(m);
        }
        // Step 2: within each size group, hash and deduplicate
        Map<String, FileModel> seen = new LinkedHashMap<>();
        for (List<FileModel> group : bySizeMap.values()) {
            if (group.size() < 2) continue;
            for (FileModel m : group) {
                File f = new File(m.absolutePath);
                if (!f.isFile()) continue;
                String hash = AppUtil.sha256(f);
                if (hash == null) continue;
                if (seen.containsKey(hash)) {
                    // Duplicate – delete it
                    long size = f.length();
                    if (f.delete()) {
                        r.trackDelete(size);
                        r.addLog("👯 Deleted duplicate: " + m.name + " (" + AppUtil.formatSize(size) + ")");
                    }
                } else {
                    seen.put(hash, m);
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No duplicates found.");
        return r;
    }

    private ExecResult deleteEmptyFolders(List<FileModel> files) {
        ExecResult r = new ExecResult();
        // Collect all directories, sorted deepest-first
        List<File> dirs = new ArrayList<>();
        for (FileModel m : files) {
            if (m.isDirectory) dirs.add(new File(m.absolutePath));
        }
        dirs.sort((a, b) -> b.getAbsolutePath().length() - a.getAbsolutePath().length());
        for (File dir : dirs) {
            if (!dir.exists()) continue;
            File[] children = dir.listFiles();
            if (children != null && children.length == 0 && dir.delete()) {
                r.filesAffected++;
                r.addLog("🗑️ Removed empty folder: " + dir.getName());
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No empty folders found.");
        return r;
    }

    private ExecResult deleteCategoryFiles(List<FileModel> files, String category) {
        ExecResult r = new ExecResult();
        for (FileModel m : files) {
            if (m.isDirectory || !category.equals(m.category)) continue;
            File f = new File(m.absolutePath);
            if (f.exists()) {
                long size = f.length();
                if (f.delete()) {
                    r.trackDelete(size);
                    r.addLog("🧹 " + m.name);
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ Nothing to clean.");
        return r;
    }

    private ExecResult deleteThumbnails(List<FileModel> files) {
        ExecResult r = new ExecResult();
        for (FileModel m : files) {
            if (!m.isDirectory) continue;
            if (".thumbnails".equals(m.name) || "thumbnails".equalsIgnoreCase(m.name)) {
                File dir = new File(m.absolutePath);
                File[] thumbs = dir.listFiles();
                long freed = 0;
                if (thumbs != null) {
                    for (File t : thumbs) { freed += t.length(); t.delete(); }
                }
                if (dir.delete()) {
                    r.trackDelete(freed);
                    r.addLog("🖼️ Deleted .thumbnails in " + m.parentPath);
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No thumbnail caches found.");
        return r;
    }

    private ExecResult deleteTempFiles(List<FileModel> files) {
        ExecResult r = new ExecResult();
        Set<String> tempExts = new HashSet<>(Arrays.asList("tmp","temp","bak","old","dmp"));
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            if (tempExts.contains(m.extension)) {
                File f = new File(m.absolutePath);
                long size = f.length();
                if (f.delete()) {
                    r.trackDelete(size);
                    r.addLog("⏱️ " + m.name);
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No temp files found.");
        return r;
    }

    private ExecResult deleteCrashLogs(List<FileModel> files) {
        ExecResult r = new ExecResult();
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            String lo = m.name.toLowerCase(Locale.ROOT);
            if (lo.endsWith(".log") || lo.contains("crash") || lo.contains("anr") || lo.contains("bugreport")) {
                File f = new File(m.absolutePath);
                long size = f.length();
                if (f.delete()) {
                    r.trackDelete(size);
                    r.addLog("🚨 " + m.name);
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No crash logs found.");
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // SOCIAL / APP CLEANUP commands
    // ═══════════════════════════════════════════════════════════════════════

    private ExecResult cleanWhatsAppSent(List<FileModel> files) {
        ExecResult r = new ExecResult();
        for (FileModel m : files) {
            if (m.isDirectory || !"WHATSAPP_SENT".equals(m.subCategory)) continue;
            File f = new File(m.absolutePath);
            long size = f.length();
            if (f.delete()) {
                r.trackDelete(size);
                r.addLog("📤 " + m.name);
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ WhatsApp sent folder is already clean.");
        return r;
    }

    private ExecResult cleanAppData(List<FileModel> files, String appName) {
        ExecResult r = new ExecResult();
        String appLo = appName.toLowerCase(Locale.ROOT);
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            if (m.parentPath != null && m.parentPath.toLowerCase(Locale.ROOT).contains(appLo)) {
                if (m.parentPath.contains("Android/data") || m.parentPath.contains(".cache")) {
                    File f = new File(m.absolutePath);
                    long size = f.length();
                    if (f.delete()) {
                        r.trackDelete(size);
                    }
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No " + appName + " cache found.");
        else r.addLog("✅ Cleaned " + r.filesAffected + " files from " + appName + " cache");
        return r;
    }

    private ExecResult cleanByFolderName(List<FileModel> files, String folderName) {
        ExecResult r = new ExecResult();
        for (FileModel m : files) {
            if (!m.isDirectory || !folderName.equals(m.name)) continue;
            File dir = new File(m.absolutePath);
            if (dir.exists()) {
                long[] freed = {0};
                countAndDelete(dir, freed);
                r.trackDelete(freed[0]);
                r.addLog("🗂️ Deleted " + folderName + " at " + m.parentPath);
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No " + folderName + " found.");
        return r;
    }

    private ExecResult cleanBuildOutputs(List<FileModel> files) {
        ExecResult r = new ExecResult();
        Set<String> buildDirs = new HashSet<>(Arrays.asList("build", "dist", "out", ".gradle"));
        for (FileModel m : files) {
            if (!m.isDirectory || !buildDirs.contains(m.name)) continue;
            // Only delete if inside a code project
            if (m.parentPath != null) {
                File parent = new File(m.parentPath);
                if (new File(parent, "build.gradle").exists()
                        || new File(parent, "package.json").exists()
                        || new File(parent, "pom.xml").exists()) {
                    File dir = new File(m.absolutePath);
                    long[] freed = {0};
                    countAndDelete(dir, freed);
                    r.trackDelete(freed[0]);
                    r.addLog("🏗️ Cleaned " + m.name + "/ in " + parent.getName());
                }
            }
        }
        if (r.filesAffected == 0) r.addLog("✅ No build output folders found.");
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ANALYSIS commands
    // ═══════════════════════════════════════════════════════════════════════

    private ExecResult findLargestFiles(List<FileModel> files, int topN) {
        ExecResult r = new ExecResult();
        List<FileModel> sorted = files.stream()
                .filter(f -> !f.isDirectory && f.sizeBytes > 0)
                .sorted((a, b) -> Long.compare(b.sizeBytes, a.sizeBytes))
                .limit(topN)
                .collect(Collectors.toList());
        r.addLog("🔍 Top " + topN + " largest files:");
        int rank = 1;
        for (FileModel m : sorted) {
            r.addLog(String.format(Locale.US, "  %2d. %s  (%s)", rank++, m.name, AppUtil.formatSize(m.sizeBytes)));
        }
        r.filesAffected = sorted.size();
        return r;
    }

    private ExecResult findUnusedFiles(List<FileModel> files) {
        ExecResult r = new ExecResult();
        long threshold = System.currentTimeMillis() - 365L * 24 * 60 * 60 * 1000;
        List<FileModel> unused = files.stream()
                .filter(f -> !f.isDirectory && f.lastModified < threshold)
                .sorted((a, b) -> Long.compare(a.lastModified, b.lastModified))
                .limit(50)
                .collect(Collectors.toList());
        long totalSize = unused.stream().mapToLong(f -> f.sizeBytes).sum();
        r.addLog("🕸️ " + unused.size() + " files not modified in 1+ year (" + AppUtil.formatSize(totalSize) + "):");
        for (FileModel m : unused) {
            r.addLog("  • " + m.name + " (" + AppUtil.formatSize(m.sizeBytes) + ")");
        }
        r.filesAffected = unused.size();
        return r;
    }

    private ExecResult analyzeStorageUsage(List<FileModel> files) {
        ExecResult r = new ExecResult();
        Map<String, long[]> catStats = new LinkedHashMap<>();
        long totalSize = 0;
        for (FileModel m : files) {
            if (m.isDirectory) continue;
            String cat = m.category != null ? m.category : "OTHER";
            catStats.computeIfAbsent(cat, k -> new long[]{0, 0});
            catStats.get(cat)[0]++;           // count
            catStats.get(cat)[1] += m.sizeBytes;
            totalSize += m.sizeBytes;
        }
        r.addLog("📊 Storage breakdown (" + AppUtil.formatSize(totalSize) + " total):");
        final long finalTotal = totalSize;
        catStats.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]))
                .forEach(e -> {
                    String cat   = e.getKey();
                    long   count = e.getValue()[0];
                    long   size  = e.getValue()[1];
                    int    pct   = finalTotal > 0 ? (int)(size * 100 / finalTotal) : 0;
                    r.addLog(String.format(Locale.US, "  %-12s %5d files  %8s  (%d%%)",
                            cat, count, AppUtil.formatSize(size), pct));
                });
        r.filesAffected = (int) files.stream().filter(f -> !f.isDirectory).count();
        return r;
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════════════

    /** Returns (or creates) /sdcard/Organized[/subDir] */
    private File organizedRoot(String subDir) {
        File base = new File(Environment.getExternalStorageDirectory(), "Organized");
        File root = subDir != null ? new File(base, subDir) : base;
        AppUtil.ensureDir(root);
        return root;
    }

    private void countAndDelete(File dir, long[] freed) {
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) {
                if (c.isDirectory()) countAndDelete(c, freed);
                else { freed[0] += c.length(); c.delete(); }
            }
        }
        dir.delete();
    }
}
