package com.ddaypen.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DatabaseUrlTest {

    @Test
    void Render_형식_주소를_JDBC로_바꾼다() {
        DatabaseUrl.Jdbc j = DatabaseUrl.parse("postgresql://ddaypen_user:p%40ss:w0rd@dpg-abc123-a:5432/ddaypen");
        assertThat(j.url()).isEqualTo("jdbc:postgresql://dpg-abc123-a:5432/ddaypen");
        assertThat(j.username()).isEqualTo("ddaypen_user");
        assertThat(j.password()).isEqualTo("p@ss:w0rd"); // 퍼센트 인코딩·콜론 포함 비밀번호
        assertThat(j.toString()).doesNotContain("p@ss");
    }

    @Test
    void 포트가_없으면_5432이고_쿼리는_그대로_둔다() {
        DatabaseUrl.Jdbc j = DatabaseUrl.parse("postgres://u:p@db.example.com/app?sslmode=require");
        assertThat(j.url()).isEqualTo("jdbc:postgresql://db.example.com:5432/app?sslmode=require");
    }

    @Test
    void Neon_형식_주소도_JDBC로_바꾼다() {
        DatabaseUrl.Jdbc j = DatabaseUrl.parse(
                "postgresql://neondb_owner:pw@ep-cool-1234.ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require");
        assertThat(j.url()).isEqualTo(
                "jdbc:postgresql://ep-cool-1234.ap-southeast-1.aws.neon.tech:5432/neondb?sslmode=require&channel_binding=require");
        assertThat(j.username()).isEqualTo("neondb_owner");
    }

    @Test
    void 형식이_틀리면_값을_드러내지_않고_거부한다() {
        assertThatThrownBy(() -> DatabaseUrl.parse("mysql://u:secret@h/db"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("secret");
        assertThatThrownBy(() -> DatabaseUrl.parse("postgres://h/db")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void DDAYPEN_DB_URL이_이미_있으면_건드리지_않는다() {
        System.clearProperty("DDAYPEN_DB_URL");
        DatabaseUrl.applyFrom(java.util.Map.of("DATABASE_URL", "postgres://u:p@h:1/d", "DDAYPEN_DB_URL", "jdbc:postgresql://x/y"));
        assertThat(System.getProperty("DDAYPEN_DB_URL")).isNull();
        DatabaseUrl.applyFrom(java.util.Map.of("DATABASE_URL", "postgres://u:p@h:1/d"));
        assertThat(System.getProperty("DDAYPEN_DB_URL")).isEqualTo("jdbc:postgresql://h:1/d");
        System.clearProperty("DDAYPEN_DB_URL");
        System.clearProperty("DDAYPEN_DB_USERNAME");
        System.clearProperty("DDAYPEN_DB_PASSWORD");
    }
}
