package com.database.enums;

// @AI-Begin Mt2Ev 20260625 Claude
/**
 * 数据脱敏类型，每种类型自带掩码算法。
 */
public enum MaskType {
    /** 手机号：保留前 3 后 4，如 138****1234 */
    PHONE {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            String v = value.trim();
            if (v.length() < 7) {
                return mask(v.length());
            }
            return v.substring(0, 3) + repeat(v.length() - 7) + v.substring(v.length() - 4);
        }
    },
    /** 身份证：保留前 6 后 4 */
    IDCARD {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            String v = value.trim();
            if (v.length() < 11) {
                return mask(v.length());
            }
            return v.substring(0, 6) + repeat(v.length() - 10) + v.substring(v.length() - 4);
        }
    },
    /** 邮箱：保留首字符与域名，如 a***@x.com */
    EMAIL {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            String v = value.trim();
            int at = v.indexOf('@');
            if (at <= 0) {
                return mask(v.length());
            }
            String name = v.substring(0, at);
            String domain = v.substring(at);
            String head = name.substring(0, 1);
            return head + repeat(Math.max(name.length() - 1, 1)) + domain;
        }
    },
    /** 银行卡：保留后 4 */
    BANKCARD {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            String v = value.trim();
            if (v.length() <= 4) {
                return mask(v.length());
            }
            return repeat(v.length() - 4) + v.substring(v.length() - 4);
        }
    },
    /** 自定义：全部掩码 */
    CUSTOM {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            return mask(value.trim().length());
        }
    };

    /**
     * 对明文执行脱敏。
     */
    public abstract String apply(String value);

    static String repeat(int n) {
        if (n <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append('*');
        }
        return sb.toString();
    }

    static String mask(int len) {
        return repeat(Math.max(len, 1));
    }

    /**
     * 解析脱敏类型，非法时返回 CUSTOM。
     */
    public static MaskType fromName(String name) {
        if (name == null) {
            return CUSTOM;
        }
        for (MaskType t : values()) {
            if (t.name().equalsIgnoreCase(name.trim())) {
                return t;
            }
        }
        return CUSTOM;
    }
}
// @AI-End Mt2Ev 20260625 Claude
