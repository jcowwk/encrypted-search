package com.example.encsearch.member;

import java.time.LocalDate;

public record Member(long id, String name, LocalDate birthDate) {
}
