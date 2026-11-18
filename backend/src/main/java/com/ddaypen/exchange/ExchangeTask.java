package com.ddaypen.exchange;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * "프롬프트 내보내기 / 결과 가져오기"에서 작업 종류(메모 분석, 나중에 문구 생성)마다 바뀌는 부분.
 * 요청 ID·만료·소유자·분당 제한·JSON 추출은 {@link ManualExchange}가 공통으로 맡는다. AiProvider와는 별개다.
 *
 * @param <C> 작업 입력(예: 과목·범위 항목·메모)
 * @param <R> 검증을 통과한 결과
 */
public interface ExchangeTask<C, R> {

    /** 요청 ID에 함께 저장하는 작업 종류(20자까지) */
    String kind();

    /** 서비스 AI에 보내는 것과 같은 프롬프트(지시문 + 입력). 수동용 지시는 ManualExchange가 덧붙인다 */
    String prompt(C input);

    /** 입력의 지문. 프롬프트를 만든 뒤 입력이 바뀌었는지 가져올 때 비교한다 */
    String fingerprint(C input);

    /** 붙여 넣은 JSON을 이 작업의 스키마로 검사한다. problems가 비었을 때만 value를 쓴다 */
    Checked<R> check(JsonNode root, C input);

    record Checked<R>(R value, List<Problem> problems) {
    }
}
