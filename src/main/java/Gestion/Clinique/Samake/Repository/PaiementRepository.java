package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Paiement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Date;
import java.util.List;

public interface PaiementRepository extends JpaRepository<Paiement, Long> {
    interface Encaissement {
        Date getDatePaiement();
        float getMontant();
    }

    List<Encaissement> findByEstPayeTrueAndEstAnnuleFalseAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
            Date debut, Date fin);

    /** Encaissements historiques de l'ancien circuit, conservés en lecture seule pour les totaux. */
    @Query("select coalesce(sum(p.montant), 0) from Paiement p where p.estPaye = true and p.estAnnule = false")
    double totalHistorique();
}
