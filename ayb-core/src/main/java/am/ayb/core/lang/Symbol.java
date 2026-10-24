package am.ayb.core.lang;

/** A named element found by workspace search: a class, method, field and so on. */
public record Symbol(String name, String container, Kind kind, Location location) {

    public enum Kind { CLASS, INTERFACE, ENUM, ANNOTATION, RECORD, METHOD, CONSTRUCTOR, FIELD, CONSTANT, PACKAGE, OTHER }
}
