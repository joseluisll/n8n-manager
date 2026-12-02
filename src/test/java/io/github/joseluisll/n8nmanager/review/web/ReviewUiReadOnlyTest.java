package io.github.joseluisll.n8nmanager.review.web;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US-12.4: the review UI performs no writes — every route is GET-only,
 * by construction.
 */
class ReviewUiReadOnlyTest {

    private static final Set<String> WRITE_MAPPINGS = Set.of(
            "PostMapping", "PutMapping", "DeleteMapping", "PatchMapping");

    @Test
    void everyRouteIsGetOnly() {
        for (Method m : ReviewUiController.class.getDeclaredMethods()) {
            boolean hasGetMapping = false;
            for (var annotation : m.getAnnotations()) {
                String name = annotation.annotationType().getSimpleName();
                assertTrue(!WRITE_MAPPINGS.contains(name),
                        () -> m.getName() + " must not carry " + name);
                if (name.equals("RequestMapping")) {
                    throw new AssertionError(m.getName()
                            + " uses raw @RequestMapping; every route must be a @GetMapping");
                }
                hasGetMapping |= name.equals("GetMapping");
            }
            // only assert route-ness for handlers: @ResponseBody methods
            for (var annotation : m.getAnnotations()) {
                if (annotation.annotationType().getSimpleName().equals("ResponseBody")) {
                    assertTrue(hasGetMapping,
                            () -> m.getName() + " is a handler without a @GetMapping route");
                }
            }
        }
    }
}
