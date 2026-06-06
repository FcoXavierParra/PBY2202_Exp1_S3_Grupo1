package com.minimarket.config;

import com.minimarket.entity.Categoria;
import com.minimarket.entity.Producto;
import com.minimarket.entity.Rol;
import com.minimarket.entity.Usuario;
import com.minimarket.repository.CategoriaRepository;
import com.minimarket.repository.ProductoRepository;
import com.minimarket.repository.RolRepository;
import com.minimarket.repository.UsuarioRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Set;

/**
 * Inicializa datos de prueba al arrancar la aplicacion (base de datos H2 en memoria):
 *  - Los tres roles del dominio: ROLE_CLIENTE, ROLE_EMPLEADO, ROLE_GERENTE.
 *  - Un usuario de ejemplo por cada rol, con la contrasena cifrada con BCrypt.
 *
 * Reemplaza al data.sql planteado en la semana 1: al cifrar en tiempo de ejecucion
 * se garantiza que el hash siempre corresponde a la contrasena conocida (password123).
 */
@Configuration
public class DataInitializer {

    @Bean
    public CommandLineRunner initData(RolRepository rolRepository,
                                      UsuarioRepository usuarioRepository,
                                      PasswordEncoder passwordEncoder,
                                      CategoriaRepository categoriaRepository,
                                      ProductoRepository productoRepository) {
        return args -> {
            Rol gerente = obtenerOCrearRol(rolRepository, "ROLE_GERENTE");
            Rol empleado = obtenerOCrearRol(rolRepository, "ROLE_EMPLEADO");
            Rol cliente = obtenerOCrearRol(rolRepository, "ROLE_CLIENTE");

            crearUsuarioSiNoExiste(usuarioRepository, passwordEncoder,
                    "gerente", "password123", Set.of(gerente));
            crearUsuarioSiNoExiste(usuarioRepository, passwordEncoder,
                    "empleado1", "password123", Set.of(empleado));
            crearUsuarioSiNoExiste(usuarioRepository, passwordEncoder,
                    "cliente1", "password123", Set.of(cliente));

            crearCatalogoDemoSiVacio(categoriaRepository, productoRepository);
        };
    }

    /**
     * Siembra un catalogo de ejemplo (categorias y productos) si aun no existen
     * productos, para que los endpoints de lectura devuelvan datos reales.
     */
    private void crearCatalogoDemoSiVacio(CategoriaRepository categoriaRepository,
                                          ProductoRepository productoRepository) {
        if (productoRepository.count() > 0) {
            return;
        }
        Categoria abarrotes = nuevaCategoria(categoriaRepository, "Abarrotes");
        Categoria bebidas = nuevaCategoria(categoriaRepository, "Bebidas");

        nuevoProducto(productoRepository, "Arroz 1kg", 1290.0, 50, abarrotes);
        nuevoProducto(productoRepository, "Fideos 400g", 890.0, 80, abarrotes);
        nuevoProducto(productoRepository, "Agua mineral 1.5L", 990.0, 120, bebidas);
        nuevoProducto(productoRepository, "Jugo de naranja 1L", 1490.0, 60, bebidas);
    }

    private Categoria nuevaCategoria(CategoriaRepository categoriaRepository, String nombre) {
        Categoria categoria = new Categoria();
        categoria.setNombre(nombre);
        return categoriaRepository.save(categoria);
    }

    private void nuevoProducto(ProductoRepository productoRepository,
                               String nombre, Double precio, Integer stock, Categoria categoria) {
        Producto producto = new Producto();
        producto.setNombre(nombre);
        producto.setPrecio(precio);
        producto.setStock(stock);
        producto.setCategoria(categoria);
        productoRepository.save(producto);
    }

    private Rol obtenerOCrearRol(RolRepository rolRepository, String nombre) {
        return rolRepository.findByNombre(nombre).orElseGet(() -> {
            Rol rol = new Rol();
            rol.setNombre(nombre);
            return rolRepository.save(rol);
        });
    }

    private void crearUsuarioSiNoExiste(UsuarioRepository usuarioRepository,
                                        PasswordEncoder passwordEncoder,
                                        String username, String password, Set<Rol> roles) {
        if (usuarioRepository.findByUsername(username).isEmpty()) {
            Usuario usuario = new Usuario();
            usuario.setUsername(username);
            usuario.setPassword(passwordEncoder.encode(password));
            usuario.setRoles(roles);
            usuarioRepository.save(usuario);
        }
    }
}
