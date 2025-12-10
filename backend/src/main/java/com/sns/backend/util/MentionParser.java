// com.sns.backend.util.MentionParser
package com.sns.backend.util;

import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class MentionParser {

    /**
     * @mention 추출용: 문장 속에서 "@loginId" 패턴을 뽑아낸다.
     * 허용: 유니코드 문자(한글 포함) + 숫자 + . _ - , 길이 1~50
     */
    private static final Pattern MENTION_IN_TEXT =
            Pattern.compile("@([\\p{L}\\p{N}._-]{1,50})", Pattern.UNICODE_CASE);

    /**
     * 리스트 유효성 검사용(맨 앞의 @ 없이 순수 loginId만 있는 경우)
     */
    private static final Pattern LOGIN_ID =
            Pattern.compile("^[\\p{L}\\p{N}._-]{1,50}$", Pattern.UNICODE_CASE);

    /** 본문에서 @mention들을 추출하여 중복 없이(입력 순서 유지) 반환 */
    public Set<String> extract(String text) {
        if (text == null || text.isBlank()) return Set.of();
        Matcher m = MENTION_IN_TEXT.matcher(text);
        Set<String> out = new LinkedHashSet<>();
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /**
     * 클라이언트가 보낸 mentions 배열 정규화:
     * - 맨 앞의 @ 제거
     * - 트림
     * - (선택) 소문자화: loginId 대소문자 무시 정책이면 유지
     * - 허용 문자/길이 검증(LOGIN_ID 정규식으로 필터)
     * - 중복 제거(원 순서 유지)
     */
    public List<String> normalize(List<String> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        return raw.stream()
                .filter(Objects::nonNull)
                .map(s -> s.replaceFirst("^@", "").trim())
                //.map(String::toLowerCase) // 대소문자 무시 정책이면 주석 해제
                .filter(s -> !s.isBlank() && LOGIN_ID.matcher(s).matches())
                .distinct()
                .toList();
    }
}
