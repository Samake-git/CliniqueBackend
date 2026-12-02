package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Paiement;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Date;
import java.util.List;
import java.util.Optional;

public interface PaiementRepository extends JpaRepository<Paiement, Long> {
    interface Encaissement {
        Date getDatePaiement();
        float getMontant();
    }

    List<Encaissement> findByEstPayeTrueAndEstAnnuleFalseAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
            Date debut, Date fin);

    // Méthode pour obtenir la somme totale des paiements
    List<Paiement> findByEstPayeTrueAndEstAnnuleFalse();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Paiement> findForUpdateById(Long id);
}
