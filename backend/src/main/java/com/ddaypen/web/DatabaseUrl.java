package com.ddaypen.web;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Render 등은 DB 주소를 postgres://사용자:비밀번호@호스트:포트/DB 한 줄(DATABASE_URL)로 준다.
 * DDAYPEN_DB_URL이 비어 있고 DATABASE_URL이 있으면 시작할 때 JDBC 주소·사용자·비밀번호로 바꿔 시스템 속성으로 넣는다.
 * 값은 로그에 남기지 않는다.
 */
public final class DatabaseUrl {

    private DatabaseUrl() {
    }

    public record Jdbc(String url, String username, String password) {

        @Override
        public String toString() {
            return "Jdbc[url=" + url + ", username=" + username + ", password=***]";
        }
    }

    /** postgres:// 또는 postgresql:// 주소를 JDBC로. 형식이 다르면 IllegalArgumentException(값은 메시지에 넣지 않음) */
    public static Jdbc parse(String databaseUrl) {
        URI uri = URI.create(databaseUrl.trim());
        if (!"postgres".equals(uri.getScheme()) && !"postgresql".equals(uri.getScheme())) {
            throw new IllegalArgumentException("DATABASE_URL은 postgres://로 시작해야 해요.");
        }
        String userInfo = uri.getRawUserInfo();
        if (userInfo == null || uri.getHost() == null || uri.getPath() == null || uri.getPath().length() < 2) {
            throw new IllegalArgumentException("DATABASE_URL에 사용자·호스트·DB 이름이 있어야 해요.");
        }
        int colon = userInfo.indexOf(':');
        String user = decode(colon < 0 ? userInfo : userInfo.substring(0, colon));
        String password = colon < 0 ? "" : decode(userInfo.substring(colon + 1));
        int port = uri.getPort() < 0 ? 5432 : uri.getPort();
        String url = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getRawPath()
                + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        return new Jdbc(url, user, password);
    }

    /** main에서 부른다. 이미 DDAYPEN_DB_URL이 있으면(로컬·직접 설정) 건드리지 않는다 */
    public static void applyFrom(Map<String, String> env) {
        String databaseUrl = env.get("DATABASE_URL");
        String explicit = env.get("DDAYPEN_DB_URL");
        if (databaseUrl == null || databaseUrl.isBlank() || (explicit != null && !explicit.isBlank())) {
            return;
        }
        Jdbc jdbc = parse(databaseUrl);
        System.setProperty("DDAYPEN_DB_URL", jdbc.url());
        System.setProperty("DDAYPEN_DB_USERNAME", jdbc.username());
        System.setProperty("DDAYPEN_DB_PASSWORD", jdbc.password());
    }

    private static String decode(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }
}
