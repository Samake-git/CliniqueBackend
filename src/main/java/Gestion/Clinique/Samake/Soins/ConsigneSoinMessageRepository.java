package Gestion.Clinique.Samake.Soins;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ConsigneSoinMessageRepository extends JpaRepository<ConsigneSoinMessage, Long> {
    List<ConsigneSoinMessage> findByConsigne_IdInOrderByIdAsc(Collection<Long> consignes);
}
