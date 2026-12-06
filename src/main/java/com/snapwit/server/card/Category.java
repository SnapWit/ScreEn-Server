package com.snapwit.server.card;

import jakarta.persistence.*;

@Entity
@Table(name = "categories")
public class Category {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Integer id;
    private String name;

    protected Category() {}
    public Integer getId() { return id; }
    public String getName() { return name; }
}
