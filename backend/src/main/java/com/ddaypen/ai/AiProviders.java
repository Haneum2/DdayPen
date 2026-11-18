package com.ddaypen.ai;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 공급자 종류 → 구현체. 테스트에서는 모의 공급자 묶음으로 바꿔 끼운다 */
@Component
public class AiProviders {

    private final Map<AiProvider.Type, AiProvider> byType = new EnumMap<>(AiProvider.Type.class);

    public AiProviders(List<AiProvider> providers) {
        providers.forEach(p -> byType.put(p.type(), p));
    }

    public AiProvider get(AiProvider.Type type) {
        AiProvider provider = byType.get(type);
        if (provider == null) {
            throw new IllegalStateException("AI 공급자 구현이 없습니다: " + type);
        }
        return provider;
    }
}
