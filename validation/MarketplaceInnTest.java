import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import rpg.characters.*;
import rpg.classes.*;
import rpg.items.*;
import rpg.marketplace.*;
import rpg.marketplace.api.*;
import rpg.persistence.CampaignSaveResult;
import rpg.ui.*;
import rpg.world.inns.InnDefinition;

public class MarketplaceInnTest {
 static int checks;
 static void check(boolean condition) { checks++; if (!condition) throw new AssertionError("Check " + checks); }
 static String listing(String seller, String status) {
  return "{\"id\":\"one\",\"sellerId\":\""+seller+"\",\"itemId\":\"test_item\",\"quantity\":2,\"unitPrice\":10,\"totalPrice\":20,\"status\":\""+status+"\"}";
 }
 static String reward(String status) {
  return "{\"id\":\"reward\",\"transactionId\":\"tx\",\"sellerId\":\"Tester\",\"amount\":20,\"status\":\""+status+"\"}";
 }
 static ConsoleInput input(String text) { return new ConsoleInput(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))); }
 static Party party;
 static Item item;
 static ItemCatalog catalog;
 static MarketplaceApiClient api;
 static AtomicInteger requests = new AtomicInteger();
 static String operation;
 static boolean reject;
 static void exercise(String action, String commands, int expectedItems, int expectedGold, int failures) {
  operation=action; requests.set(0);
  int[] saves={0};
  var menu=new MarketplaceMenu(input(commands),catalog,new MarketplaceTransactionService(party,catalog,"Tester",api));
  menu.open(()->{
   saves[0]++;
   check(party.getInventory().getQuantity(item)==expectedItems);
   check(party.getGold()==expectedGold);
   return saves[0]<=failures ? CampaignSaveResult.FILE_WRITE_FAILED : CampaignSaveResult.SUCCESS;
  });
  check(saves[0]==(reject?0:1+failures));
  check(requests.get()==1);
 }
 public static void main(String[] args) throws Exception {
  var definitions=new PlayableClassLoader().load(Path.of("data/playable_classes.txt"));
  party=new Party(new PlayableCharacter("Tester",definitions.getById("flagelo_iniciante"),List.of(),new CharacterGrowthCalculator()));
  party.addGold(1000);
  item=new BasicItem(new ItemDefinition("test_item",ItemCategory.MATERIAL,true,1,2,"Test","Test item"));
  catalog=new ItemCatalog(); catalog.register(item); party.getInventory().addItem(item,10);
  var inn=new InnMenu(party,input("4\n"));
  check(inn.open("Test city",new InnDefinition("inn","city","Test inn","Test description",10))==InnMenu.Selection.MARKETPLACE);
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{
   exchange.getRequestBody().readAllBytes();
   String path=exchange.getRequestURI().getPath();
   boolean post=exchange.getRequestMethod().equals("POST");
   int status=200;
   String response;
   if(post) {
    requests.incrementAndGet();
    if(reject) {status=409;response="{}";}
    else if(path.endsWith("claim")) response=reward("CLAIMED");
    else {status=operation.equals("create")?201:200;response=listing("Tester","ACTIVE");}
   } else if(path.contains("rewards")) response="["+reward("PENDING")+"]";
   else response="["+listing(operation.equals("purchase")?"Other":"Tester","ACTIVE")+"]";
   var bytes=response.getBytes(StandardCharsets.UTF_8);
   exchange.sendResponseHeaders(status,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
  });
  server.start();
  api=new MarketplaceApiClient("http://127.0.0.1:"+server.getAddress().getPort());
  PrintStream output=System.out;
  var captured=new ByteArrayOutputStream();
  System.setOut(new PrintStream(captured,true,StandardCharsets.UTF_8));
  try {
   exercise("create","2\n1\n2\n10\n0\n0\n",8,1000,0);
   exercise("purchase","1\n1\n1\n0\n0\n",10,980,0);
   exercise("cancel","3\n1\n1\n0\n0\n",12,980,0);
   exercise("claim","4\n1\n1\n0\n0\n",12,1000,0);
   // A failed local save cannot return or repeat the remote transaction.
   exercise("create","2\n1\n2\n10\n0\n1\n1\n0\n0\n",10,1000,2);
   reject=true;
   exercise("purchase","1\n1\n1\n0\n0\n",10,1000,0);
   check(party.getInventory().getQuantity(item)==10 && party.getGold()==1000);
   reject=false;
   var menu=new MarketplaceMenu(input("2\n0\n0\n"),catalog,new MarketplaceTransactionService(party,catalog,"Tester",api));
   menu.open(()->{throw new AssertionError("Cancelled action must not save");});
   check(captured.toString(StandardCharsets.UTF_8).contains("Campanha salva automaticamente."));
   check(captured.toString(StandardCharsets.UTF_8).contains("Salve a campanha antes de continuar."));
  } finally { System.setOut(output);server.stop(0); }
  System.out.println("PASS: " + checks + " checks: INN entry, four autosaves, save retries, rejection and cancellation");
 }
}
