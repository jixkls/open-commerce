package io.github.jixkls.testfixture.violation;

import org.springframework.modulith.Modulithic;

/** Root of a deliberately broken module layout: module {@code a} reaches into the internals of module {@code b}. */
@Modulithic
public class ViolationFixtureApplication {
}
