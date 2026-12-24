package Gestion.Clinique.Samake.HorsLigne;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Réponse déjà donnée à une requête rejouée après une coupure : la même clé ne crée jamais deux fois la même saisie. */
@Entity
@Table(name = "requete_idempotente", uniqueConstraints = @UniqueConstraint(name = "uk_requete_idempotente", columnNames = {"cle", "utilisateur_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RequeteIdempotente {
    private static final int CORPS_MAX = 512 * 1024;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 64)
    private String cle;
    @Column(name = "utilisateur_id", nullable = false)
    private Long utilisateurId;
    @Column(nullable = false, length = 300)
    private String chemin;
    @Column(nullable = false)
    private int statut;
    @Column(name = "type_contenu", length = 120)
    private String typeContenu;
    @Column(columnDefinition = "TEXT")
    private String corps;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    RequeteIdempotente(String cle, Long utilisateurId, String chemin, int statut, String typeContenu, String corps) {
        this.cle = cle;
        this.utilisateurId = utilisateurId;
        this.chemin = chemin;
        this.statut = statut;
        this.typeContenu = typeContenu;
        this.corps = corps == null || corps.length() > CORPS_MAX ? null : corps;
        this.creeLe = Instant.now();
    }
}
