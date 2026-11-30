package com.saucierconsulting.micamera;

/** Plain-JVM test for PinHash. Run by scripts/check.sh (javac + java, no Android needed). */
public class PinHashTest {
    static int failures = 0;
    static void expect(boolean cond, String what) { if (!cond) { failures++; System.out.println("FAIL: " + what); } }

    static String digits(int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(i % 10); return b.toString(); }

    public static void main(String[] a) {
        String h = PinHash.hash("4821");
        expect(h.startsWith("pbkdf2-sha256$"), "format prefix");
        expect(!h.contains("4821"), "hash doesn't contain the PIN");
        expect(PinHash.verify("4821", h), "right PIN verifies");
        expect(!PinHash.verify("4822", h), "wrong PIN fails");
        expect(!PinHash.verify("", h), "empty PIN fails");
        expect(!PinHash.verify("4821", null), "no stored hash fails");
        expect(!PinHash.verify("4821", "garbage"), "malformed hash fails");
        expect(!h.equals(PinHash.hash("4821")), "salt makes hashes differ");
        expect(PinHash.isValid("0000") && PinHash.isValid(digits(12)), "4 and 12 digits valid");
        expect(!PinHash.isValid("123") && !PinHash.isValid(digits(13)), "3 and 13 digits invalid");
        expect(!PinHash.isValid("12a4") && !PinHash.isValid(null), "non-digits invalid");
        boolean threw = false;
        try { PinHash.hash("12"); } catch (IllegalArgumentException e) { threw = true; }
        expect(threw, "hash rejects invalid PIN");
        System.out.println("PinHash tests: " + (failures == 0 ? "all passed" : failures + " failed"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
