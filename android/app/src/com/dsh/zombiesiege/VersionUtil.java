package com.dsh.zombiesiege;

/** 版本号比较（纯 Java，可在 JVM 上测试）。 */
public final class VersionUtil {
    private VersionUtil() {}

    /** 把 "v1.2.3" 这类字符串解析成数字段；遇到后缀（如 -beta）停止。 */
    public static int[] parse(String v) {
        String s = v == null ? "" : v.trim();
        int start = 0;
        while (start < s.length() && !Character.isDigit(s.charAt(start))) start++;
        s = s.substring(start);
        java.util.ArrayList<Integer> list = new java.util.ArrayList<>();
        StringBuilder num = new StringBuilder();
        for (int i = 0; i <= s.length(); i++) {
            char c = i < s.length() ? s.charAt(i) : '.';
            if (c >= '0' && c <= '9') {
                num.append(c);
            } else {
                if (num.length() > 0) {
                    try {
                        list.add(Integer.parseInt(num.toString()));
                    } catch (NumberFormatException e) {
                        list.add(0);
                    }
                    num.setLength(0);
                } else if (c != '.') {
                    break;
                }
            }
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    /** a > b 返回 1，相等 0，a < b 返回 -1。 */
    public static int compare(String a, String b) {
        int[] x = parse(a), y = parse(b);
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int av = i < x.length ? x[i] : 0;
            int bv = i < y.length ? y[i] : 0;
            if (av != bv) return av < bv ? -1 : 1;
        }
        return 0;
    }
}
