package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
        name = "place",
        indexes = {
                @Index(name = "idx_place_provider_pid", columnList = "provider, provider_place_id"),
                @Index(name = "idx_place_lat_lng", columnList = "lat, lng")
        }
)
public class Place {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "place_id")
    private Long placeId;

    @Column(name = "name", length = 200, nullable = false)
    private String name;

    @Column(name = "address", length = 255)
    private String address;

    @Column(name = "lat")
    private Double lat;

    @Column(name = "lng")
    private Double lng;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", length = 20)
    private Provider provider; // DB는 VARCHAR, 코드는 Enum으로 안전하게 관리

    @Column(name = "provider_place_id", length = 100)
    private String providerPlaceId;

    // 편의 메서드 (필요시)
    public boolean hasProviderKey() {
        return provider != null && providerPlaceId != null && !providerPlaceId.isBlank();
    }

    // 좌표가 비슷한지(미터 단위 오차 허용) 체크할 때 사용할 수도 있음
    public boolean isSameCoord(Place other, double epsilon) {
        if (other == null) return false;
        return Math.abs(this.lat - other.lat) <= epsilon
                && Math.abs(this.lng - other.lng) <= epsilon;
    }

    public enum Provider {
        NAVER, KAKAO;
        // 필요하면 GOOGLE, NONE 등 추가

        /** null/빈문자 허용, 대소문자 무시, 잘못된 값이면 IllegalArgumentException */
        public static Provider safeValueOf(String name) {
            if (name == null || name.isBlank()) return null; // provider 칼럼이 NULL 가능하면 OK
            try {
                return Provider.valueOf(name.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("지원하지 않는 provider: " + name);
            }
        }
    }
}
