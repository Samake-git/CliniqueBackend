package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Facture extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false, unique = true)
    private Ticket ticket;
    @Column(nullable = false)
    private Instant dateCreation;
    @ElementCollection
    @CollectionTable(name = "facture_ligne", joinColumns = @JoinColumn(name = "facture_id"))
    @OrderColumn(name = "position_ligne")
    private List<Ligne> lignes = new ArrayList<>();

    public Facture(Ticket ticket, String libelle, long montant) {
        this.ticket = ticket;
        this.dateCreation = Instant.now();
        lignes.add(new Ligne(libelle, 1, montant, null));
    }

    @Embeddable
    public record Ligne(@Column(nullable = false, length = 120) String libelle, int quantite, long prixUnitaire,
                        Integer analyseId) {
        public long montant() {
            return quantite * prixUnitaire;
        }
    }
}
