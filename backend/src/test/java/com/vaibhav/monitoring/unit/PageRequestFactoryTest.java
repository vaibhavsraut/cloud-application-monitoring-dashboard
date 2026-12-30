package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.exception.ApiException;
import com.vaibhav.monitoring.util.PageRequestFactory;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PageRequestFactoryTest {

    private static final Set<String> ALLOWED = Set.of("name", "createdAt");

    @Test
    void defaultSortIsAppliedWhenSortIsMissing() {
        PageRequest request = PageRequestFactory.of(0, 10, null, null, ALLOWED, "name", Sort.Direction.ASC);
        assertEquals(Sort.by(Sort.Direction.ASC, "name"), request.getSort());
        assertEquals(10, request.getPageSize());
    }

    @Test
    void whitelistedSortAndDirectionAreAccepted() {
        PageRequest request = PageRequestFactory.of(2, 25, "createdAt", "desc", ALLOWED, "name", Sort.Direction.ASC);
        assertEquals(2, request.getPageNumber());
        assertEquals(Sort.by(Sort.Direction.DESC, "createdAt"), request.getSort());
    }

    @Test
    void unknownSortFieldIsRejected() {
        assertThrows(ApiException.class, () -> PageRequestFactory.of(0, 10, "passwordHash", "asc", ALLOWED, "name", Sort.Direction.ASC));
    }

    @Test
    void invalidDirectionAndPagingAreRejected() {
        assertThrows(ApiException.class, () -> PageRequestFactory.of(0, 10, "name", "sideways", ALLOWED, "name", Sort.Direction.ASC));
        assertThrows(ApiException.class, () -> PageRequestFactory.of(-1, 10));
        assertThrows(ApiException.class, () -> PageRequestFactory.of(0, 0));
        assertThrows(ApiException.class, () -> PageRequestFactory.of(0, 1000));
    }
}
