package com.tangnurse.ai.qa.confidence;

import org.springframework.stereotype.Component;

/**
 * 证据不足时的兜底回复：高风险问题与普通问题分别措辞，统一附安全提示。
 */
@Component
public class FallbackAnswerFactory {

    public static final String RISK_TIP = "以上内容仅供健康科普参考，不能替代医生的诊断与治疗建议；如有不适请及时就医。";

    private static final String HIGH_RISK_FALLBACK =
            "该问题涉及用药剂量或急症判断，风险较高。知识库中暂未找到足够的依据，请不要自行调整用药或处置，立即就医或咨询医生。";

    private static final String GENERAL_FALLBACK =
            "知识库中暂未找到足够的资料回答这个问题。建议咨询医生或专业医护人员，获取针对你个人情况的建议。";

    public String build(boolean highRisk) {
        return highRisk ? HIGH_RISK_FALLBACK : GENERAL_FALLBACK;
    }
}
