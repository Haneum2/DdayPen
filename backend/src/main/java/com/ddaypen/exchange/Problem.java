package com.ddaypen.exchange;

/** 붙여 넣은 결과의 문제 한 곳. path: 어디(예: items[1].importance), message: 왜 */
public record Problem(String path, String message) {
}
