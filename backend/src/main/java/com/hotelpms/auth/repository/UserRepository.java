package com.hotelpms.auth.repository;

import com.hotelpms.auth.entity.RoleCode;
import com.hotelpms.auth.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    @EntityGraph(attributePaths = "roles")
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Query("""
            select u from User u join u.roles r
            where r.code in :roles and size(u.roles) = 1 and lower(u.email) not in :reservedEmails
            order by u.id desc
            """)
    Slice<User> listSingleRoleAccounts(@Param("roles") Set<RoleCode> roles,
            @Param("reservedEmails") Set<String> reservedEmails, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockAccount(@Param("id") long id);

    @Override
    @EntityGraph(attributePaths = "roles")
    Optional<User> findById(Long id);
}
