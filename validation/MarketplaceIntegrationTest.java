import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import com.sun.net.httpserver.HttpServer;
import rpg.characters.*;
import rpg.classes.*;
import rpg.items.*;
import rpg.marketplace.*;
import rpg.marketplace.api.*;

public class MarketplaceIntegrationTest {
 static int status = 200;
 static String body = "[]";
 static int checks;
 static void check(boolean result) { checks++; if (!result) throw new AssertionError("Check " + checks); }
 public static void main(String[] args) throws Exception {
  var classes = new PlayableClassLoader().load(Path.of("data/playable_classes.txt"));
  var leader = new PlayableCharacter("Tester", classes.getById("flagelo_iniciante"), List.of(), new CharacterGrowthCalculator());
  var party = new Party(leader);
  party.addGold(1000);
  var catalog = new ItemCatalog();
  var item = new BasicItem(new ItemDefinition("test_item", ItemCategory.MATERIAL, true, 1, 2, "Test", "Test item"));
  catalog.register(item);
  party.getInventory().addItem(item, 10);
  var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
  server.createContext("/", exchange -> {
   exchange.getRequestBody().readAllBytes();
   byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
   exchange.sendResponseHeaders(status, bytes.length);
   exchange.getResponseBody().write(bytes);
   exchange.close();
  });
  server.start();
  try {
   var service = new MarketplaceTransactionService(party, catalog, "Tester", new MarketplaceApiClient("http://127.0.0.1:" + server.getAddress().getPort()));
   check(service.getActiveListings().isEmpty());
   check(service.createListing("missing",1,1) == MarketplaceListingCreationResult.INVALID_ITEM);
   check(service.createListing("test_item",0,1) == MarketplaceListingCreationResult.INVALID_QUANTITY);
   check(service.createListing("test_item",11,1) == MarketplaceListingCreationResult.INSUFFICIENT_ITEMS);
   check(service.createListing("test_item",2,Integer.MAX_VALUE) == MarketplaceListingCreationResult.INVALID_UNIT_PRICE);
   var listing = new MarketplaceListing("one", "Other", "test_item", 2, 10, 20, ListingStatus.ACTIVE);
   body = "{\"id\":\"one\",\"sellerId\":\"Other\",\"itemId\":\"test_item\",\"quantity\":2,\"unitPrice\":10,\"totalPrice\":20,\"status\":\"ACTIVE\"}";
   status = 201;
   check(service.createListing("test_item",2,10) == MarketplaceListingCreationResult.SUCCESS);
   check(party.getInventory().getQuantity(item) == 8);
   status = 400;
   check(service.createListing("test_item",2,10) == MarketplaceListingCreationResult.SERVER_REJECTED);
   check(party.getInventory().getQuantity(item) == 8);
   status = 200;
   check(service.purchase(listing) == MarketplacePurchaseResult.SUCCESS);
   check(party.getGold() == 980 && party.getInventory().getQuantity(item) == 10);
   status = 409;
   check(service.purchase(listing) == MarketplacePurchaseResult.LISTING_NOT_ACTIVE);
   check(party.getGold() == 980 && party.getInventory().getQuantity(item) == 10);
   var own = new MarketplaceListing("one", "Tester", "test_item", 2, 10, 20, ListingStatus.ACTIVE);
   check(service.purchase(own) == MarketplacePurchaseResult.CANNOT_BUY_OWN_LISTING);
   status = 200;
   check(service.cancelListing(own) == MarketplaceListingCancellationResult.SUCCESS);
   check(party.getInventory().getQuantity(item) == 12);
   body = "{\"id\":\"reward\",\"transactionId\":\"tx\",\"sellerId\":\"Tester\",\"amount\":20,\"status\":\"CLAIMED\"}";
   var reward = new PendingReward("reward", "tx", "Tester", 20, RewardStatus.PENDING);
   check(service.claimReward(reward) == MarketplaceRewardClaimResult.SUCCESS);
   check(party.getGold() == 1000);
   status = 409;
   check(service.claimReward(reward) == MarketplaceRewardClaimResult.REWARD_NOT_PENDING);
   check(party.getGold() == 1000);
   body = "invalid json"; status = 200;
   try { service.getActiveListings(); throw new AssertionError("Malformed JSON accepted"); } catch (java.io.IOException expected) { checks++; }
  } finally { server.stop(0); }
  var offline = new MarketplaceTransactionService(party,catalog,"Tester",new MarketplaceApiClient("http://127.0.0.1:"+server.getAddress().getPort()));
  check(offline.createListing("test_item",2,10) == MarketplaceListingCreationResult.API_UNAVAILABLE);
  check(party.getInventory().getQuantity(item) == 12);
  check(offline.purchase(new MarketplaceListing("one","Other","test_item",2,10,20,ListingStatus.ACTIVE)) == MarketplacePurchaseResult.API_UNAVAILABLE);
  check(party.getGold() == 1000);
  System.out.println("PASS: " + checks + " checks");
 }
}
