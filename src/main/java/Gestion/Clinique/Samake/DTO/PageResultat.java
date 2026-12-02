package Gestion.Clinique.Samake.DTO;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;

/** Une page d'une liste longue : la base ne renvoie que les lignes affichées, avec le total pour la pagination. */
public record PageResultat<T>(List<T> contenu, long total, int page, int taille) {
    public static final int TAILLE_MAX = 100;

    public static <T> PageResultat<T> de(Page<T> page) {
        return new PageResultat<>(page.getContent(), page.getTotalElements(), page.getNumber(), page.getSize());
    }

    /** Page demandée, bornée (0 à 100 lignes) pour qu'aucun appel ne relise toute une table. */
    public static PageRequest demande(int page, int taille, Sort tri) {
        return PageRequest.of(Math.max(0, page), Math.min(Math.max(1, taille), TAILLE_MAX), tri);
    }

    /** Motif LIKE insensible à la casse ; les caractères spéciaux saisis sont pris littéralement. */
    public static String motif(String terme) {
        String t = terme == null ? "" : terme.trim().toLowerCase(java.util.Locale.ROOT);
        return "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
