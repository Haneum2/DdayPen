package com.ddaypen.schedule;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * docs/schedule-rules.md 5장의 조정 값. 기본값이 곧 문서 값이고, application.properties의
 * ddaypen.schedule.* 로 바꿀 수 있다. 계수 목록의 순서는 각 enum 선언 순서를 따른다.
 */
@ConfigurationProperties("ddaypen.schedule")
public record ScheduleRules(
        @DefaultValue("0.15") double bufferRatio,
        @DefaultValue("22") int todayCutoffHour,
        @DefaultValue("10") int slot,
        @DefaultValue("30") int minTask,
        @DefaultValue("120") int maxTask,
        @DefaultValue("120") int itemBaseMin,
        @DefaultValue("480") int wholeScopeMin,
        /** HIGH, NORMAL, UNSURE */
        @DefaultValue({"1.5", "1.0", "1.0"}) List<Double> importanceFactors,
        /** SMALL, NORMAL, LARGE */
        @DefaultValue({"0.5", "1.0", "2.0"}) List<Double> volumeFactors,
        /** 난이도 1~5 */
        @DefaultValue({"0.7", "0.85", "1.0", "1.2", "1.4"}) List<Double> difficultyFactors,
        /** 학습량 1~5 */
        @DefaultValue({"1.3", "1.15", "1.0", "0.85", "0.7"}) List<Double> studyAmountFactors,
        /** LOW, NORMAL, HIGH */
        @DefaultValue({"0.8", "1.0", "1.2"}) List<Double> weightFactors,
        @DefaultValue("0.3") double reviewRatio,
        @DefaultValue("0.1") double finalRatio,
        @DefaultValue("60") int finalMin,
        @DefaultValue("180") int finalMax,
        @DefaultValue("0.5") double examDayRatio,
        /** 빼기 후보 점수의 종류 계수 */
        @DefaultValue("1.0") double learnScore,
        @DefaultValue("0.6") double reviewScore,
        @DefaultValue("1") int imminentDays) {

    /** 설정 파일 없이 문서 기본값으로 만든다(단위 테스트용). */
    public static ScheduleRules defaults() {
        return Binder.get(new org.springframework.core.env.StandardEnvironment())
                .bindOrCreate("ddaypen.schedule", ScheduleRules.class);
    }
}
