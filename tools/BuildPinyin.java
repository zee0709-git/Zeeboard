import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * CC-CEDICT -> từ điển pinyin gọn cho bàn phím:
 *   mỗi dòng: pinyin_không_dấu_viết_liền \t điểm \t từ1 từ2 từ3 ... (chữ giản thể, từ thông dụng trước)
 * Thứ tự ưu tiên ước lượng (CEDICT không có tần suất): danh sách chữ / từ thông dụng,
 * số mục từ có chứa chữ đó, số từ ghép có chứa từ đó; tên riêng, dị thể, cổ ngữ xếp sau.
 * Cách dùng: java BuildPinyin.java <cedict_ts.u8> <common_chars.txt> <common_words.txt> <out.txt>
 */
public class BuildPinyin {
    /** âm đọc chính của các chữ đa âm hay gặp */
    static final Map<String, String> PRIMARY = new HashMap<>();
    static {
        String[] p = {"么","me", "了","le", "着","zhe", "得","de", "地","de", "的","de", "都","dou", "还","hai",
            "长","chang", "行","xing", "为","wei", "和","he", "重","zhong", "大","da", "会","hui", "只","zhi",
            "那","na", "哪","na", "没","mei", "觉","jue", "乐","le", "要","yao", "看","kan", "过","guo", "种","zhong",
            "什","shen", "相","xiang", "好","hao", "中","zhong", "发","fa", "当","dang", "便","bian", "少","shao",
            "说","shuo", "数","shu", "差","cha", "将","jiang", "处","chu", "调","diao", "应","ying", "空","kong",
            "正","zheng", "教","jiao", "朝","chao", "传","chuan", "似","si", "给","gei", "吗","ma", "嘛","ma", "呢","ne", "吧","ba", "啊","a"};
        for (int i = 0; i < p.length; i += 2) PRIMARY.put(p[i], p[i + 1]);
    }

    static boolean cjk(int c) { return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF) || c == 0x3007; }

    public static void main(String[] a) throws Exception {
        List<String> lines = Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8);
        String commonChars = new String(Files.readAllBytes(Paths.get(a[1])), StandardCharsets.UTF_8).replaceAll("\\s", "");
        Map<Integer, Integer> charRank = new HashMap<>();
        for (int i = 0, r = 0; i < commonChars.length(); ) {
            int cp = commonChars.codePointAt(i); i += Character.charCount(cp);
            if (!charRank.containsKey(cp)) charRank.put(cp, r++);
        }
        Map<String, Integer> wordRank = new HashMap<>();
        int wr = 0;
        for (String w : new String(Files.readAllBytes(Paths.get(a[2])), StandardCharsets.UTF_8).split("\\s+")) {
            if (!w.isEmpty() && !wordRank.containsKey(w)) wordRank.put(w, wr++);
        }

        class E { String key, simp; boolean proper, weak; }
        List<E> entries = new ArrayList<>();
        Map<Integer, Integer> charCount = new HashMap<>();
        for (String line : lines) {
            if (line.startsWith("#")) continue;
            int b1 = line.indexOf('['), b2 = line.indexOf(']');
            if (b1 < 0 || b2 < b1) continue;
            String[] head = line.substring(0, b1).trim().split(" ");
            if (head.length < 2) continue;
            String simp = head[1];
            boolean ok = !simp.isEmpty();
            for (int i = 0; i < simp.length() && ok; ) { int cp = simp.codePointAt(i); i += Character.charCount(cp); ok = cjk(cp); }
            if (!ok) continue;
            String py = line.substring(b1 + 1, b2).trim();
            StringBuilder key = new StringBuilder();
            boolean proper = false, bad = false;
            for (String syl : py.split(" ")) {
                if (syl.isEmpty()) continue;
                if (Character.isUpperCase(syl.charAt(0))) proper = true;
                String s = syl.toLowerCase(Locale.ROOT).replace("u:", "v").replaceAll("[0-9]", "");
                if (!s.matches("[a-z]+")) { bad = true; break; }
                key.append(s);
            }
            if (bad || key.length() == 0) continue;
            String defs = line.substring(b2 + 1);
            boolean weak = defs.matches(".*/(old |archaic |obsolete )?variant of [^/]*/\\s*$") || defs.contains("/(archaic)") ||
                defs.contains("/(old)") || defs.startsWith(" /surname ") && defs.indexOf('/', 2) == defs.length() - 1 ||
                defs.contains("(Cantonese)") || defs.contains("(Taiwan pr.)") && simp.length() == 1;
            E e = new E(); e.key = key.toString(); e.simp = simp; e.proper = proper; e.weak = weak;
            entries.add(e);
            if (!proper) for (int i = 0; i < simp.length(); ) { int cp = simp.codePointAt(i); i += Character.charCount(cp); charCount.merge(cp, 1, Integer::sum); }
        }
        // số từ ghép (không phải tên riêng) có chứa mỗi từ 2 chữ
        Map<String, Integer> contain = new HashMap<>();
        Set<String> twoChar = new HashSet<>();
        for (E e : entries) if (e.simp.length() == 2) twoChar.add(e.simp);
        for (E e : entries) {
            if (e.proper || e.simp.length() < 3) continue;
            for (int i = 0; i + 2 <= e.simp.length(); i++) {
                String sub = e.simp.substring(i, i + 2);
                if (twoChar.contains(sub)) contain.merge(sub, 1, Integer::sum);
            }
        }

        Map<String, Map<String, Double>> byKey = new TreeMap<>();
        for (E e : entries) {
            double s = 0;
            int n = e.simp.codePointCount(0, e.simp.length());
            if (n == 1) {
                int cp = e.simp.codePointAt(0);
                Integer r = charRank.get(cp);
                s = (r != null ? 200 - 150.0 * r / Math.max(1, charRank.size()) : 0) + Math.log(1 + charCount.getOrDefault(cp, 0)) * 2;
                // chữ đa âm: âm phụ xếp sau (么 đọc me, không đẩy lên đầu ma)
                String main = PRIMARY.get(e.simp);
                if (main != null) s = main.equals(e.key) ? Math.max(s + 40, 190) : s - 70;
            } else {
                Integer r = wordRank.get(e.simp);
                double charScore = 0;
                for (int i = 0; i < e.simp.length(); ) {
                    int cp = e.simp.codePointAt(i); i += Character.charCount(cp);
                    Integer cr = charRank.get(cp);
                    charScore += cr != null ? 10 - 8.0 * cr / Math.max(1, charRank.size()) : -4;
                }
                s = (r != null ? 120 - 40.0 * r / Math.max(1, wordRank.size()) : 0) + charScore / n * 3
                    + Math.log(1 + contain.getOrDefault(e.simp, 0)) * 6 - (n > 2 ? (n - 2) * 3 : 0);
            }
            if (e.proper) s -= 25;
            if (e.weak) s -= 40;
            byKey.computeIfAbsent(e.key, k -> new HashMap<>()).merge(e.simp, s, Math::max);
        }

        try (Writer w = new OutputStreamWriter(new BufferedOutputStream(new FileOutputStream(a[3])), StandardCharsets.UTF_8)) {
            int keys = 0, words = 0;
            for (Map.Entry<String, Map<String, Double>> k : byKey.entrySet()) {
                List<Map.Entry<String, Double>> list = new ArrayList<>(k.getValue().entrySet());
                list.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
                int cap = k.getKey().length() <= 6 ? 80 : 12;
                // điểm của pinyin = điểm từ tốt nhất (để xếp gợi ý khi đang gõ dở)
                StringBuilder sb = new StringBuilder(k.getKey()).append('\t').append((int) Math.round(list.get(0).getValue())).append('\t');
                int c = 0;
                for (Map.Entry<String, Double> x : list) { if (c++ >= cap) break; if (c > 1) sb.append(' '); sb.append(x.getKey()); words++; }
                w.write(sb.append('\n').toString());
                keys++;
            }
            System.out.println("keys=" + keys + " words=" + words);
        }
    }
}
