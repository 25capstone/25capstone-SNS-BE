// PlaceRepository.java
package com.sns.backend.repository;

import com.sns.backend.entity.Place;
import com.sns.backend.entity.Place.Provider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PlaceRepository extends JpaRepository<Place, Long> {
    Optional<Place> findByProviderAndProviderPlaceId(Provider provider, String providerPlaceId);

    // 좌표 근사치(약 30m)로 탐색: 0.0003도 ≈ 33m (위도 기준)
    default Optional<Place> findNearby(double lat, double lng, double epsilon) {
        return findFirstByLatBetweenAndLngBetween(lat - epsilon, lat + epsilon, lng - epsilon, lng + epsilon);
    }

    Optional<Place> findFirstByLatBetweenAndLngBetween(
            double latMin, double latMax, double lngMin, double lngMax);

    // ★ 좌표가 없을 때 이름/주소로 유사 매칭
    Optional<Place> findFirstByNameIgnoreCaseAndAddressIgnoreCase(String name, String address);

    // 주소가 없는 경우 이름만으로
    Optional<Place> findFirstByNameIgnoreCase(String name);
}
