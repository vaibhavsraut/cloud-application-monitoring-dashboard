package com.vaibhav.monitoring.util;

import com.vaibhav.monitoring.exception.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.util.Set;

/** Builds safe PageRequest objects. Only whitelisted sort properties are accepted. */
public final class PageRequestFactory {

    public static final int MAX_PAGE_SIZE = 100;

    private PageRequestFactory() {
    }

    public static PageRequest of(int page, int size) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "page must be 0 or higher");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size);
    }

    public static PageRequest of(int page, int size, String sort, String direction, Set<String> allowed, String defaultField, Sort.Direction defaultDirection) {
        PageRequest base = of(page, size);
        if (sort == null || sort.isBlank()) {
            return base.withSort(Sort.by(defaultDirection, defaultField));
        }
        if (!allowed.contains(sort)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported sort field '" + sort + "'. Allowed: " + allowed);
        }
        Sort.Direction dir;
        try {
            dir = (direction == null || direction.isBlank()) ? defaultDirection : Sort.Direction.fromString(direction);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "direction must be asc or desc");
        }
        return base.withSort(Sort.by(dir, sort));
    }
}
