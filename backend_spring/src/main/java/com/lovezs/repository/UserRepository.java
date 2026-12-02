package com.lovezs.repository;

import com.lovezs.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Integer> {

    Optional<UserEntity> findByUsername(String username);

    boolean existsByUsername(String username);

    @Query("select u from UserEntity u where u.id <> :id")
    List<UserEntity> findOtherUsers(Integer id);
}
