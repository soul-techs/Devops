package com.example.devops.controller;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/messages")
public class MessageController {
    private final JdbcClient jdbc;

    public MessageController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Message(Integer id, String content) {}

        @GetMapping
        public List<Message> all(){
            return jdbc.sql("SELECT id, content FROM message")
                    .query(Message.class).list();
        }

        @PostMapping
        public void add(@RequestBody Message m){
            jdbc.sql("INSERT INTO message(content) VALUES (:c)")
                    .param("c", m.content()).update();
        }
    }

