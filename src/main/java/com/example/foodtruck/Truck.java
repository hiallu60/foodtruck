package com.example.foodtruck;

import jakarta.persistence.*;
import jakarta.servlet.http.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import java.io.*;
import javax.imageio.ImageIO;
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
 Boolean archived;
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
 Long revision, menuRevision;
 void bump(boolean menu){
  revision=revision==null?1:revision+1;
  if(menu)menuRevision=revision;
 }
}
@Entity
class MenuImage {
 @Id int id;
 @Lob byte[] bytes;
 String mime;
}
@Entity @Getter @Table(indexes={@Index(name="ticket_browser",columnList="browser_id"),@Index(name="ticket_placed",columnList="placed")})
class Ticket {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
 @Column(unique=true) String token;
 String channel;
 @Column(length=4096) String summary;
 @Column(name="browser_id") String browser;
 Integer units;
 @Column(length=4096) String itemLines;
 public Map<String,Integer> getItems(){
  Map<String,Integer> items=new LinkedHashMap<>();
  if(summary==null)return items;
  String[] lines=itemLines!=null?itemLines.split("\\n"):summary.split("(?<=× [1-9]), ");
  for(String line:lines){
   int pos=line.lastIndexOf(" × ");
   if(pos>0)items.merge(line.substring(0,pos),Integer.parseInt(line.substring(pos+3)),Integer::sum);
  }
  return items;
 }
 int total, stage;
 @Enumerated(EnumType.STRING) Payment payment;
 enum Payment { CARD, TRANSFER }
 public String getPaymentLabel(){return payment==null?"미기록":payment==Payment.CARD?"카드결제":"계좌이체";}
 LocalDateTime placed;
 public String getStatus(){return List.of("미접수","조리중","완료","취소").get(stage);}
}

@Controller @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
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
 Shift lock(){Shift sh=db.find(Shift.class,1);db.refresh(sh,LockModeType.PESSIMISTIC_WRITE);return sh;}
 @ModelAttribute("shift") Shift current(HttpServletResponse response){
  response.setHeader("Cache-Control","no-store");
  return db.find(Shift.class,1);
 }
 static LocalDate today(){return LocalDate.now(SEOUL);}
 String owner(HttpServletRequest req,HttpServletResponse res){
  if(req.getCookies()!=null)for(Cookie c:req.getCookies())
   if(c.getName().equals("truckOwner")&&c.getValue().matches("[a-f0-9-]{36}"))return c.getValue();
  String key=UUID.randomUUID().toString();
  res.addHeader("Set-Cookie",ResponseCookie.from("truckOwner",key).path("/").httpOnly(true)
    .secure(req.isSecure()).sameSite("Strict").maxAge(Duration.ofDays(30)).build().toString());
  return key;
 }
 List<Ticket> mine(String key){
  return db.createQuery("from Ticket where browser=:k and (placed>=:a or stage<2) order by id",Ticket.class)
    .setParameter("k",key).setParameter("a",today().minusDays(1).atStartOfDay()).getResultList();
 }
 String menu(Model m,boolean admin){
  m.addAttribute("admin",admin);
  m.addAttribute("dishes",db.createQuery("from Dish where archived is null or archived=false order by id",Dish.class).getResultList());
  m.addAttribute("nonce",UUID.randomUUID().toString());
  return "menu";
 }
 @GetMapping("/") String home(Model m,HttpServletRequest req,HttpServletResponse res){
  m.addAttribute("mine",mine(owner(req,res)));return menu(m,false);
 }
 @GetMapping("/admin/menu") String counter(HttpSession s,Model m){
  return staff(s)?menu(m,true):"redirect:/admin";
 }
 @GetMapping("/admin") String admin(HttpSession s,Model m,@RequestParam(defaultValue="0") int tab,
    @RequestParam(required=false) LocalDate date){
  if(!staff(s))return "login";
  if(tab<0||tab>2)return "redirect:/admin";
  boolean history=date!=null||!db.find(Shift.class,1).active;
  if(date==null)date=today();
  var rows=db.createQuery("from Ticket where placed>=:a and placed<:b order by id",Ticket.class)
    .setParameter("a",date.atStartOfDay()).setParameter("b",date.plusDays(1).atStartOfDay()).getResultList();
  m.addAttribute("history",history);m.addAttribute("date",date.toString());m.addAttribute("tab",tab);
  m.addAttribute("today",today().toString());
  m.addAttribute("count",rows.size());
  m.addAttribute("cancelled",rows.stream().filter(t->t.stage==3).count());
  if(history){
   var completed=rows.stream().filter(t->t.stage==2).toList();
   Map<String,Integer> sales=new LinkedHashMap<>();
   db.createQuery("select name from Dish where archived is null or archived=false order by id",String.class).getResultList().forEach(n->sales.put(n,0));
   completed.forEach(t->t.getItems().forEach((n,q)->sales.merge(n,q,Integer::sum)));
   m.addAttribute("sales",sales.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).toList());
   m.addAttribute("peak",Math.max(1,Collections.max(sales.values())));
   m.addAttribute("sold",sales.values().stream().mapToLong(Integer::longValue).sum());
   m.addAttribute("sum",completed.stream().mapToLong(Ticket::getTotal).sum());
  }
  m.addAttribute("counts",java.util.stream.IntStream.range(0,3).mapToLong(i->rows.stream().filter(t->t.stage==i).count()).toArray());
  m.addAttribute("rows",history?rows:rows.stream().filter(t->t.stage==tab).toList());
  return "admin";
 }
 @PostMapping("/login") String login(@RequestParam String pin,HttpSession s,Model m){
  if(pin.isBlank()||!pin.equals(System.getenv("ADMIN_PIN"))){m.addAttribute("error",true);return "login";}
  s.setAttribute("staff",true);return "redirect:/admin";
 }
 @PostMapping("/logout") String logout(HttpSession s){s.invalidate();return "redirect:/";}
 @PostMapping("/manage") String manage(HttpSession s,@RequestParam int dish,@RequestParam boolean value){
  check(s);Shift shift=lock();
  if(dish==0)shift.active=value;
  else db.find(Dish.class,dish).sold=value;
  shift.bump(true);return dish==0?"redirect:/admin":"redirect:/admin/menu";
 }
 @PostMapping("/dish/remove") String remove(HttpSession s,@RequestParam int id,RedirectAttributes flash){
  check(s);Shift sh=lock();
  Dish d=db.find(Dish.class,id);
  if(d==null||Boolean.TRUE.equals(d.archived))throw new ResponseStatusException(NOT_FOUND);
  d.archived=true;sh.bump(true);
  flash.addFlashAttribute("notice",d.name+" 메뉴를 제거했어요. 기존 주문은 유지됩니다.");
  return "redirect:/admin/menu";
 }
 @PostMapping("/dish") String add(HttpSession s,@RequestParam String name,@RequestParam int price,
    @RequestParam MultipartFile image,@RequestParam(defaultValue="") String url,RedirectAttributes flash){
  check(s);String back="redirect:/admin/menu";
  name=name.strip().replaceAll("[\\r\\n]+"," ");url=url.strip();
  if(name.isEmpty()||name.length()>30||price<1||price>1000000||
    (image.isEmpty()&&(!url.startsWith("https://")||url.length()>250))){
   flash.addFlashAttribute("notice","이름, 가격과 이미지 파일 또는 HTTPS 주소를 확인해 주세요.");return back;
  }
  MenuImage pic=null;
  if(!image.isEmpty()){
   try(var stream=ImageIO.createImageInputStream(image.getInputStream())){
    var reader=ImageIO.getImageReaders(stream).next();
    try{
     reader.setInput(stream);
     String fmt=reader.getFormatName().toLowerCase(Locale.ROOT);
     if(!Set.of("jpeg","png").contains(fmt)||image.getSize()>1024*1024||
       (long)reader.getWidth(0)*reader.getHeight(0)>16000000)throw new IOException();
     pic=new MenuImage();pic.bytes=image.getBytes();pic.mime="image/"+fmt;
    }finally{reader.dispose();}
   }catch(Exception e){flash.addFlashAttribute("notice","1MB 이하의 JPG, PNG 사진을 선택해 주세요.");return back;}
  }
  Shift shift=lock();
  int id=db.createQuery("select max(id) from Dish",Integer.class).getSingleResult()+1;
  if(db.createQuery("select count(d) from Dish d where archived is null or archived=false",Long.class).getSingleResult()>=50){flash.addFlashAttribute("notice","메뉴는 50개까지 등록할 수 있어요.");return back;}
  if(pic!=null){pic.id=id;db.persist(pic);url="/photo/"+id;}
  Dish d=new Dish();d.id=id;d.name=name;d.price=price;d.photo=url;
  db.persist(d);shift.bump(true);flash.addFlashAttribute("notice",name+" 등록 완료");return back;
 }
 @GetMapping("/photo/{id}") ResponseEntity<byte[]> photo(@PathVariable int id){
  MenuImage p=db.find(MenuImage.class,id);
  if(p==null)throw new ResponseStatusException(NOT_FOUND);
  return ResponseEntity.ok().header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.maxAge(Duration.ofDays(7)))
   .contentType(MediaType.parseMediaType(p.mime)).body(p.bytes);
 }
 @PostMapping("/next") String next(HttpSession s,@RequestParam long id,@RequestParam int stage,@RequestParam(required=false) Ticket.Payment payment,RedirectAttributes f){
  check(s);Shift shift=lock();
  if(!shift.active||stage<0||stage>1)return "redirect:/admin";
  if(stage==0 && payment==null)throw new ResponseStatusException(BAD_REQUEST);
  var queue=db.createQuery("from Ticket where placed>=:a and stage=:s order by id",Ticket.class)
   .setParameter("a",today().atStartOfDay()).setParameter("s",stage).setMaxResults(1).getResultList();
  if(!queue.isEmpty()&&queue.get(0).id==id){
   Ticket t=queue.get(0);
   if(stage==0){
    t.payment=payment;
    f.addFlashAttribute("notice","#"+id+" "+t.getPaymentLabel()+" 확인 · 접수 승인 및 조리 시작");
   }
   t.stage++;shift.bump(false);
  }
  else f.addFlashAttribute("notice","먼저 들어온 주문부터 처리해 주세요.");
  return "redirect:/admin?tab="+stage;
 }
 @PostMapping("/order") String order(HttpSession s,HttpServletRequest req,HttpServletResponse res,
     @RequestParam boolean counter,@RequestParam UUID nonce,@RequestParam Map<String,String> data,RedirectAttributes flash){
  if(counter)check(s);
  String back=counter?"redirect:/admin/menu":"redirect:/";
  Shift shift=lock();
  String token=nonce.toString();
  String target=counter?back:"redirect:/status/"+token;
  if(!db.createQuery("from Ticket where token=:t",Ticket.class).setParameter("t",token).getResultList().isEmpty())return target;
  Ticket t=new Ticket();t.token=token;t.channel=counter?"현장":"모바일";t.units=0;
  if(!counter)t.browser=owner(req,res);
  StringJoiner lines=new StringJoiner("\n");
  Set<String> pending=new HashSet<>();
  data.forEach((k,v)->{if(k.matches("q[0-9]+")&&!v.equals("0"))pending.add(k);});
  for(Dish d:db.createQuery("from Dish where archived is null or archived=false order by id",Dish.class).getResultList()){
   pending.remove("q"+d.id);
   String q=data.getOrDefault("q"+d.id,"0");
   if(q.equals("0"))continue;
   if(!shift.active||d.sold||!q.matches("[1-9]")){
    flash.addFlashAttribute("notice","영업 상태와 품절 여부, 수량을 다시 확인해 주세요.");return back;
   }
   int n=Integer.parseInt(q);t.units+=n;t.total+=d.price*n;lines.add(d.name+" × "+q);
  }
  if(!pending.isEmpty()){flash.addFlashAttribute("notice","제거된 메뉴가 있어요. 주문을 다시 확인해 주세요.");return back;}
  if(t.total==0){flash.addFlashAttribute("notice","메뉴를 선택해 주세요.");return back;}
  t.itemLines=lines.toString();t.summary=t.itemLines.replace("\n",", ");t.placed=LocalDateTime.now(SEOUL);db.persist(t);shift.bump(false);
  if(counter)flash.addFlashAttribute("notice","현장 주문 #"+t.id+" 등록 완료 · 주문 관리에서 결제를 확인해 주세요");
  return target;
 }
 @PostMapping("/cancel") String cancel(@RequestParam long id,@CookieValue(name="truckOwner",defaultValue="") String key,RedirectAttributes f){
  Shift shift=lock();Ticket t=db.find(Ticket.class,id);
  if(t==null||!key.equals(t.browser))throw new ResponseStatusException(FORBIDDEN);
  if(shift.active&&t.stage==0&&today().equals(t.placed.toLocalDate())){
   t.stage=3;shift.bump(false);
  }else f.addFlashAttribute("notice","현재 상태에서는 취소할 수 없어요.");
  return "redirect:/lookup?number="+id;
 }
 String show(Ticket t,Model m,String key){
  m.addAttribute("t",t);m.addAttribute("own",key.equals(t.browser));
  m.addAttribute("current",today().equals(t.placed.toLocalDate()));return "status";
 }
 @GetMapping("/lookup") String lookup(@RequestParam String number,Model m,RedirectAttributes flash,
    @CookieValue(name="truckOwner",defaultValue="") String key){
  Ticket t=null;
  try{t=db.find(Ticket.class,Long.valueOf(number.trim()));}catch(NumberFormatException ignored){}
  if(t==null){flash.addFlashAttribute("notice","주문번호를 확인해 주세요.");return "redirect:/";}
  return show(t,m,key);
 }
 @GetMapping("/status/{token}") String status(@PathVariable String token,Model m,
    @CookieValue(name="truckOwner",defaultValue="") String key){
  return show(db.createQuery("from Ticket where token=:t",Ticket.class).setParameter("t",token)
   .getResultStream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND)),m,key);
 }
 @GetMapping("/live") @ResponseBody Map<String,Object> live(@RequestParam(defaultValue="0") long number,
   @RequestParam(defaultValue="false") boolean admin,@CookieValue(name="truckOwner",defaultValue="") String key){
  Shift sh=db.find(Shift.class,1);
  Map<String,Integer> stages=new LinkedHashMap<>();
  if(!admin&&!key.isEmpty())for(Object[] row:db.createQuery(
   "select id,stage from Ticket where browser=:k and (placed>=:a or stage<2)",Object[].class)
   .setParameter("k",key).setParameter("a",today().minusDays(1).atStartOfDay()).getResultList())
   stages.put(row[0].toString(),(Integer)row[1]);
  if(number>0&&!stages.containsKey(""+number)){
   Ticket t=db.find(Ticket.class,number);if(t!=null)stages.put(""+number,t.stage);
  }
  return Map.of("rev",Objects.toString(sh.revision,"0"),"menu",Objects.toString(sh.menuRevision,"0"),"stages",stages,"day",today().toString());
 }
}