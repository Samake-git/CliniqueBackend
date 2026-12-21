package Gestion.Clinique.Samake.Model;


import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
public class TechnicienLaboratoire extends Utilisateur {
    // L'identifiant est celui d'Utilisateur (héritage JOINED) : le redéclarer ici laissait celui du parent vide.
    @ManyToOne
    @JoinColumn(name = "admin_id")
    private Admin admin;


}