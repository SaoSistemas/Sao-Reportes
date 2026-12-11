package com.sao.config;

import com.sao.model.Usuario;
import com.sao.repository.IOrdenRepository;
import com.sao.repository.IUsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DataInitializer implements CommandLineRunner {

    @Autowired
    private IOrdenRepository ordenRepository;

    @Autowired
    private IUsuarioRepository usuarioRepository;

    @Override
    public void run(String... args) throws Exception {
        if (usuarioRepository.count() == 0) {
            Usuario belen = new Usuario();
            belen.setUsername("Belén");
            belen.setEmail("belufigueroasao@gmail.com");
            belen.setPassword("1234");
            belen.setEsAdmin(true);
            belen.setActivo(true);
            belen.setLocalesPermitidos(List.of());

            usuarioRepository.save(belen);
            System.out.println("¡Administradora principal creada con correo belufigueroasao@gmail.com!");
        }
    }
}