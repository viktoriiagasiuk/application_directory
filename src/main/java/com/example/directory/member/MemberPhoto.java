package com.example.directory.member;

import jakarta.persistence.*;

/** A member's photo, already resized to a small JPEG. Stored in the database so it survives server restarts. */
@Entity
@Table(name = "member_photo")
public class MemberPhoto {

    /** Same value as the member's id. */
    @Id
    private Long memberId;

    @Column(nullable = false, length = 1_000_000)
    private byte[] jpeg;

    protected MemberPhoto() {
    }

    public MemberPhoto(Long memberId, byte[] jpeg) {
        this.memberId = memberId;
        this.jpeg = jpeg;
    }

    public Long getMemberId() { return memberId; }
    public byte[] getJpeg() { return jpeg; }
}
