package com.lovezs.repository;

import com.lovezs.entity.Countdown;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CountdownRepository
        extends JpaRepository<Countdown, Long>, JpaSpecificationExecutor<Countdown> {
}
