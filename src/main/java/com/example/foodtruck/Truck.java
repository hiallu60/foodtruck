package com.example.foodtruck;

import jakarta.persistence.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.time.*;
import lombok.Getter;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Entity @Getter
class Dish {
 @Id int id;
 String name, photo;
 int price;
 boolean sold;
 Dish(){}
 Dish(int i,String n,int p,String file){
  id=i; name=n; price=p;
  photo="https://foodtruck-menu-20261215.s3.ap-northeast-2.amazonaws.com/images/"+file+".jpg";
 }
}
@Entity @Getter
class Shift {
 @Id int id=1;
 boolean active=true;
}
@Entity @Getter
class Ticket {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
 @Column(unique=true) String token;
 String channel, summary;
 int total, stage;
 LocalDateTime placed;
 public String getStatus(){return List.of("접수","조리중","완료").get(stage);}
}

@Controller @Transactional
public class Truck {
 @PersistenceContext EntityManager db;
 static final ZoneId SEOUL=ZoneId.of("Asia/Seoul");
 @Bean ApplicationRunner seed(org.springframework.transaction.support.TransactionTemplate tx){
  return args->tx.executeWithoutResult(s->{
   if(db.find(Shift.class,1)==null){
    db.persist(new Shift());
    db.persist(new Dish(1,"츄러스",3000,"츄러스"));
    db.persist(new Dish(2,"핫도그",4000,"핫도그"));
    db.persist(new Dish(3,"회오리 감자",3500,"회오리%20감자"));
    db.persist(new Dish(4,"콜라",2000,"코카콜라"));
   }
  });
 }
 boolean staff(HttpSession s){return Boolean.TRUE.equals(s.getAttribute("staff"));}
 void check(HttpSession s){if(!staff(s)) throw new ResponseStatusException(FORBIDDEN);}
 Shift lock(){return db.find(Shift.class,1,LockModeType.PESSIMISTIC_WRITE);}
 @GetMapping("/") String home(Model m){return page(m,false,LocalDate.now(SEOUL));}
 @GetMapping("/admin") String admin(HttpSession s,Model m,@RequestParam(required=false) LocalDate date){
  if(!staff(s))return "login";
  return page(m,true,date==null?LocalDate.now(SEOUL):date);
 }
 String page(Model m,boolean admin,LocalDate date){
  m.addAttribute("admin",admin);
  m.addAttribute("open",db.find(Shift.class,1).active);
  m.addAttribute("dishes",db.createQuery("from Dish order by id",Dish.class).getResultList());
  m.addAttribute("nonce",UUID.randomUUID().toString());
  if(admin){
   var rows=db.createQuery("from Ticket where placed >= :a and placed < :b order by id asc",Ticket.class)
    .setParameter("a",date.atStartOfDay()).setParameter("b",date.plusDays(1).atStartOfDay()).getResultList();
   m.addAttribute("rows",rows); m.addAttribute("date",date.toString());
   m.addAttribute("sum",rows.stream().mapToLong(Ticket::getTotal).sum());
  }
  return "menu";
 }
 @PostMapping("/login") String login(@RequestParam String pin,HttpSession s,Model m){
  if(pin.isBlank()||!pin.equals(System.getenv("ADMIN_PIN"))){m.addAttribute("error",true);return "login";}
  s.setAttribute("staff",true);return "redirect:/admin";
 }
 @PostMapping("/logout") String logout(HttpSession s){s.invalidate();return "redirect:/";}
 @PostMapping("/manage") String manage(HttpSession s,@RequestParam int dish){
  check(s); Shift shift=lock();
  if(dish==0)shift.active=!shift.active;
  else {Dish d=db.find(Dish.class,dish);d.sold=!d.sold;}
  return "redirect:/admin";
 }
 @PostMapping("/next") String next(HttpSession s,@RequestParam long id,@RequestParam int stage,@RequestParam LocalDate date){
  check(s); Ticket t=db.find(Ticket.class,id,LockModeType.PESSIMISTIC_WRITE);
  if(t!=null&&stage==t.stage&&stage<2)t.stage++;
  return "redirect:/admin?date="+date;
 }
 @PostMapping("/order") String order(HttpSession s,@RequestParam boolean counter,@RequestParam UUID nonce,
     @RequestParam Map<String,String> data,org.springframework.web.servlet.mvc.support.RedirectAttributes flash){
  if(counter)check(s);
  String back=counter?"redirect:/admin":"redirect:/";
  Shift shift=lock();
  String token=nonce.toString();
  String target=counter?back:"redirect:/status/"+token;
  if(!db.createQuery("from Ticket where token=:t",Ticket.class).setParameter("t",token).getResultList().isEmpty())return target;
  Ticket t=new Ticket(); t.token=token; t.channel=counter?"현장":"모바일";
  StringJoiner lines=new StringJoiner(", ");
  for(Dish d:db.createQuery("from Dish order by id",Dish.class).getResultList()){
   String q=data.getOrDefault("q"+d.id,"0");
   if(q.equals("0"))continue;
   if(!shift.active||d.sold||!q.matches("[1-9]")){
    flash.addFlashAttribute("notice","영업 상태와 품절 여부, 수량을 다시 확인해 주세요.");return back;
   }
   t.total+=d.price*Integer.parseInt(q);lines.add(d.name+" × "+q);
  }
  if(t.total==0){flash.addFlashAttribute("notice","메뉴를 선택해 주세요.");return back;}
  t.summary=lines.toString();t.placed=LocalDateTime.now(SEOUL);db.persist(t);if(counter)flash.addFlashAttribute("notice","현장 주문 #"+t.id+" 접수 완료");return target;
 }
 @GetMapping("/lookup") String lookup(@RequestParam String number,Model m,org.springframework.web.servlet.mvc.support.RedirectAttributes flash){
  Ticket t=null;
  try {t=db.find(Ticket.class,Long.valueOf(number.trim()));} catch(NumberFormatException ignored){}
  if(t==null){flash.addFlashAttribute("notice","주문번호를 확인해 주세요.");return "redirect:/";}
  m.addAttribute("brief",true);
  m.addAttribute("t",t);
  return "status";
 }
 @GetMapping("/availability") @ResponseBody String availability(){
  return db.find(Shift.class,1).active+":"+db.createQuery("select d.id from Dish d where d.sold=true order by d.id",Integer.class).getResultList();
 }
 @GetMapping("/status/{token}") String status(@PathVariable String token,Model m){
  m.addAttribute("t",db.createQuery("from Ticket where token=:t",Ticket.class).setParameter("t",token)
   .getResultStream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND)));
  return "status";
 }
}
