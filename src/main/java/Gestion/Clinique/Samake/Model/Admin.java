package Gestion.Clinique.Samake.Model;


import jakarta.persistence.*;
import lombok.Data;


@Data
@Entity
public class Admin extends Utilisateur {
    // L'identifiant est celui d'Utilisateur (héritage JOINED) : le redéclarer ici laissait celui du parent vide.



}

