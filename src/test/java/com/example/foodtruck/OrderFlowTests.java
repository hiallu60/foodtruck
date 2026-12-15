package com.example.foodtruck;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.net.http.*;
import java.util.UUID;
import org.springframework.boot.SpringApplication;
import static org.junit.jupiter.api.Assertions.*;

class OrderFlowTests {
 String root;
 HttpClient browser(){
  return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
   .cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
 }
 String call(HttpClient c,String path,String body,int expected)throws Exception{
  var b=HttpRequest.newBuilder(URI.create(root+path));
  if(body!=null)b.header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body));
  var r=c.send(b.build(),HttpResponse.BodyHandlers.ofString());
  assertEquals(expected,r.statusCode(),path+" "+r.body());return r.body();
 }
 @Test void flow() throws Exception{
  var pin=System.getenv("ADMIN_PIN");
  org.junit.jupiter.api.Assumptions.assumeTrue(pin!=null&&pin.equals("localTestOnly"));
  try(var ctx=SpringApplication.run(FoodtruckApplication.class,"--server.port=0","--server.address=127.0.0.1","--spring.datasource.url=jdbc:h2:mem:flow","--spring.jpa.hibernate.ddl-auto=create-drop")){
   root="http://127.0.0.1:"+ctx.getEnvironment().getProperty("local.server.port");
   var a=browser();var c=browser();
   call(a,"/login","pin="+pin,200);
   call(a,"/admin/menu",null,200);
   String form="--pic\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\nTest\r\n--pic\r\nContent-Disposition: form-data; name=\"price\"\r\n\r\n1200\r\n--pic\r\nContent-Disposition: form-data; name=\"image\"; filename=\"test.png\"\r\nContent-Type: image/png\r\n\r\n";
   var photo=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");
   var req=HttpRequest.newBuilder(URI.create(root+"/dish")).header("Content-Type","multipart/form-data; boundary=pic")
    .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(form),HttpRequest.BodyPublishers.ofByteArray(photo),HttpRequest.BodyPublishers.ofString("\r\n--pic--\r\n"))).build();
   assertEquals(200,a.send(req,HttpResponse.BodyHandlers.discarding()).statusCode());
   assertTrue(call(c,"/",null,200).contains("/photo/5"));
   assertArrayEquals(photo,c.send(HttpRequest.newBuilder(URI.create(root+"/photo/5")).build(),HttpResponse.BodyHandlers.ofByteArray()).body());
   assertTrue(call(c,"/order","counter=false&q1=2&q4=1&nonce="+UUID.randomUUID(),200).contains("주문 취소"));
   call(a,"/order","counter=true&q2=1&nonce="+UUID.randomUUID(),200);
   call(c,"/order","counter=false&q3=2&nonce="+UUID.randomUUID(),200);
   call(a,"/next","id=2&stage=0&payment=TRANSFER",200);
   assertTrue(call(c,"/lookup?number=2",null,200).contains("data-stage=\"0\""));
   call(a,"/cancel","id=3",403);
   assertTrue(call(c,"/cancel","id=3",200).contains("data-stage=\"3\""));
   assertTrue(call(c,"/lookup?number=1",null,200).contains("결제 확인 대기"));
   call(a,"/next","id=1&stage=0",400);
   call(a,"/next","id=1&stage=0&payment=CASH",400);
   call(c,"/next","id=1&stage=0&payment=CARD",403);
   assertFalse(call(browser(),"/lookup?number=1",null,200).contains("결제 완료"));
   call(a,"/next","id=1&stage=0&payment=CARD",200);
   assertTrue(call(c,"/lookup?number=1",null,200).contains("결제 완료"));
   var other=call(browser(),"/lookup?number=1",null,200);
   assertTrue(other.contains("조리중"));
   assertFalse(other.contains("결제 완료")||other.contains("/payment.png")||other.contains("카드결제"));
   call(a,"/next","id=1&stage=0&payment=TRANSFER",200);
   assertTrue(call(c,"/lookup?number=1",null,200).contains("카드결제"));
   assertTrue(call(c,"/cancel","id=1",200).contains("data-stage=\"1\""));
   call(a,"/next","id=1&stage=1",200);
   call(c,"/live?number=1",null,200);
   var pass=call(c,"/lookup?number=1",null,200);
   assertTrue(pass.contains("내가 주문했어요!")&&pass.contains("츄러스")&&pass.contains("콜라"));
   assertFalse(call(a,"/lookup?number=1",null,200).contains("내가 주문했어요!"));
   call(a,"/next","id=2&stage=0&payment=TRANSFER",200);
   call(a,"/order","counter=true&q1=7&nonce="+UUID.randomUUID(),200);
   String stranger=call(browser(),"/lookup?number=1",null,200);
   assertFalse(stranger.contains("결제 완료")||stranger.contains("/payment.png")||stranger.contains("내가 주문했어요!"));
   assertTrue(pass.contains("/payment.png")&&pass.contains("결제 완료"));
   String counterStatus=call(browser(),"/lookup?number=2",null,200);
   assertFalse(counterStatus.contains("결제 완료")||counterStatus.contains("/payment.png"));
   assertFalse(counterStatus.contains("계좌이체")||counterStatus.contains("내가 주문했어요!"));
   assertFalse(call(c,"/lookup?number=3",null,200).contains("/payment.png"));
   call(c,"/dish/remove","id=1",403);
   var updated=call(a,"/dish/remove","id=1",200);
   assertTrue(updated.contains("메뉴 제거")&&!updated.contains("name=\"q1\""));
   assertFalse(call(c,"/",null,200).contains("name=\"q1\""));
   assertTrue(call(c,"/order","counter=false&q1=1&q2=1&nonce="+UUID.randomUUID(),200).contains("제거된 메뉴"));
   var report=call(a,"/manage","dish=0&value=false",200);
   assertTrue(report.contains("영업 종료"));
   String closedMenu=call(c,"/",null,200);
   assertFalse(closedMenu.contains("영업 종료")||closedMenu.contains("주문하기"));
   assertFalse(call(c,"/lookup?number=1",null,200).contains("영업 종료"));
   assertTrue(report.contains("카드결제")&&report.contains("계좌이체")&&report.contains("츄러스")&&report.contains("4건")&&report.contains("id=\"sold\">3개")&&report.contains("8,000원")&&report.contains("조리중 1건")&&report.contains("미접수 1건")&&report.contains("2개")&&report.contains("1건")&&!report.contains("/next"));
  }
 }
}