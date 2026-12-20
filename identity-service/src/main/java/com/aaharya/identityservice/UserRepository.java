package com.aaharya.identityservice;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserRepository extends JpaRepository<User,String> {
    Optional<User> findByEmail(String email);
    Optional<User> findByPhone(String phone);
    @Query(value="select * from users where email = :email or google_emails @> cast(:emails as jsonb) order by created_at limit 1", nativeQuery=true)
    Optional<User> findGoogle(@Param("email") String email, @Param("emails") String emails);
    @Query(value="select * from users where (role='seller' and google_emails @> cast(:emails as jsonb)) or (role in ('admin','superadmin') and (email=:email or google_emails @> cast(:emails as jsonb))) order by created_at limit 1", nativeQuery=true)
    Optional<User> findConsoleGoogle(@Param("email") String email, @Param("emails") String emails);
}
