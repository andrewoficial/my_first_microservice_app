package org.example.web.repository;

import java.util.Optional;

import org.example.web.entity.MyUser;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.JpaRepository;

@Profile({ "srv-offline", "srv-online" })
public interface UserRepository extends JpaRepository<MyUser, Long> {
    Optional<MyUser> findByName(String username);
}
