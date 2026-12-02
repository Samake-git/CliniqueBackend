package Gestion.Clinique.Samake.config;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** Règle d'accès effective d'une route, lue sur ses annotations {@link ModuleRequis} / {@link Acces}. */
public record RegleAcces(Acces.Perimetre perimetre, Set<ModuleStructure> modules) {

    public static RegleAcces modules(ModuleStructure... modules) {
        return new RegleAcces(null, modules.length == 0 ? Set.of() : EnumSet.of(modules[0], modules));
    }

    public static RegleAcces perimetre(Acces.Perimetre perimetre) {
        return new RegleAcces(perimetre, Set.of());
    }

    /**
     * Résout la déclaration de la méthode, sinon celle de la classe.
     * Vide si la route n'est pas déclarée ou si elle porte deux déclarations contradictoires au même niveau.
     */
    public static Optional<RegleAcces> de(HandlerMethod handler) {
        Optional<RegleAcces> methode = lire(handler.getMethod());
        if (methode == null) return Optional.empty();
        if (methode.isPresent()) return methode;
        Optional<RegleAcces> classe = lire(handler.getBeanType());
        return classe == null ? Optional.empty() : classe;
    }

    /** @return null si l'élément porte les deux annotations (ambigu), vide s'il n'en porte aucune. */
    private static Optional<RegleAcces> lire(java.lang.reflect.AnnotatedElement element) {
        ModuleRequis requis = AnnotatedElementUtils.findMergedAnnotation(element, ModuleRequis.class);
        Acces acces = AnnotatedElementUtils.findMergedAnnotation(element, Acces.class);
        if (requis != null && acces != null) return null;
        if (requis != null) return requis.value().length == 0 ? null : Optional.of(modules(requis.value()));
        if (acces != null) return Optional.of(perimetre(acces.value()));
        return Optional.empty();
    }

    @Override
    public String toString() {
        return perimetre != null ? perimetre.name() : "MODULES" + modules;
    }
}
