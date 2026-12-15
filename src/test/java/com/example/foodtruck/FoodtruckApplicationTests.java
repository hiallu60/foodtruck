package com.example.foodtruck;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FoodtruckApplicationTests {
 @Test void restart(@TempDir Path dir){
  for(int i=0;i<2;i++){
   try(var ctx=SpringApplication.run(FoodtruckApplication.class,"--server.port=0","--server.address=127.0.0.1","--spring.jpa.hibernate.ddl-auto=update","--spring.datasource.url=jdbc:h2:file:"+dir.resolve("truck").toString().replace('\\','/'))){
    var db=ctx.getBean(JdbcTemplate.class);
    if(i==0){
     db.update("update dish set sold=true where id=1");
     db.update("insert into ticket(stage,total) values (2,3000)");
    }
    assertEquals(4,db.queryForObject("select count(*) from dish",Integer.class));
    assertEquals(1,db.queryForObject("select count(*) from dish where sold=true",Integer.class));
    assertEquals(2,db.queryForObject("select stage from ticket",Integer.class));
   }
  }
 }
}