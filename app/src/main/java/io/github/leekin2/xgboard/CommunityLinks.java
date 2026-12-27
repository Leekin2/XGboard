package io.github.leekin2.xgboard;

final class CommunityLinks {
    static final String TELEGRAM_URL = "https://t.me/Xgooogle";
    static final String GITHUB_URL = "https://github.com/Leekin2/XGboard";
    static final String COFFEE_URL = "https://buymeacoffee.com/leekin";
    static final String SPONSORS_URL = "https://github.com/sponsors/Leekin2";
    // Shown verbatim and copied as-is; a single wrong character sends funds to someone else.
    static final String DONATE_USDT_ERC20 = "0x02D10d347a44E36923c9D3946F61b213Eb5573E5";

    private CommunityLinks() {}

    static String displayUrl(String url) {
        return url.startsWith("https://") ? url.substring(8) : url;
    }

    static String displayAddress(String address) {
        int mid = address.length() / 2;
        return address.substring(0, mid) + "\n" + address.substring(mid);
    }
}
