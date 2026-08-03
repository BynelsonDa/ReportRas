package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    List<User> findByActiveTrueAndRoleIn(List<UserRole> roles);
}
