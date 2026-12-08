package Gestion.Clinique.Samake.SecurityConfig;

import org.springframework.web.context.request.RequestContextHolder;

public final class StructureContext {
    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();
    private StructureContext() {}
    public static long id() {
        Long id = CURRENT.get();
        if (id == null && RequestContextHolder.getRequestAttributes() != null)
            throw new IllegalStateException("Aucune structure sélectionnée pour cette opération.");
        if (id == null) return 1L;
        return id;
    }
    public static long idOrUnassigned() {
        Long id = CURRENT.get();
        return id == null && RequestContextHolder.getRequestAttributes() != null ? 0L : id == null ? 1L : id;
    }
    public static void set(long id) {
        if (id <= 0) throw new IllegalArgumentException("Structure invalide");
        CURRENT.set(id);
    }
    public static void clear() { CURRENT.remove(); }
}
