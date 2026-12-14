import java.nio.file.Path;
import java.util.List;
import rpg.characters.*;
import rpg.classes.*;
import rpg.items.*;
import rpg.marketplace.*;
import rpg.marketplace.api.*;
public class MarketplaceLiveTest {
 static void check(boolean b) { if(!b) throw new AssertionError(); }
 public static void main(String[] args) throws Exception {
  var classes = new PlayableClassLoader().load(Path.of("data/playable_classes.txt"));
  var catalog = new ItemCatalog();
  var item = new BasicItem(new ItemDefinition("ferro",ItemCategory.MATERIAL,true,1,2,"Ferro","Test item")); catalog.register(item);
  String id = "Integration-" + System.nanoTime();
  var seller = new Party(new PlayableCharacter("Seller",classes.getById("flagelo_iniciante"),List.of(),new CharacterGrowthCalculator()));
  var buyer = new Party(new PlayableCharacter("Buyer",classes.getById("flagelo_iniciante"),List.of(),new CharacterGrowthCalculator()));
  seller.getInventory().addItem(item,10); buyer.addGold(1000);
  var api = new MarketplaceApiClient("http://localhost:18080");
  var sales = new MarketplaceTransactionService(seller,catalog,id,api);
  var purchases = new MarketplaceTransactionService(buyer,catalog,id+"-buyer",api);
  check(sales.createListing("ferro",2,10)==MarketplaceListingCreationResult.SUCCESS);
  var listing=sales.getListingsForCurrentPlayer().getFirst();
  check(purchases.purchase(listing)==MarketplacePurchaseResult.SUCCESS);
  check(purchases.purchase(listing)==MarketplacePurchaseResult.LISTING_NOT_ACTIVE);
  check(buyer.getGold()==980 && buyer.getInventory().getQuantity(item)==2);
  var reward=sales.getPendingRewardsForCurrentPlayer().getFirst();
  check(sales.claimReward(reward)==MarketplaceRewardClaimResult.SUCCESS);
  check(sales.claimReward(reward)==MarketplaceRewardClaimResult.REWARD_NOT_PENDING);
  check(seller.getGold()==20);
  check(sales.createListing("ferro",1,5)==MarketplaceListingCreationResult.SUCCESS);
  var active=sales.getListingsForCurrentPlayer().stream().filter(l->l.status()==ListingStatus.ACTIVE).findFirst().orElseThrow();
  check(sales.cancelListing(active)==MarketplaceListingCancellationResult.SUCCESS);
  check(seller.getInventory().getQuantity(item)==8);
  System.out.println("PASS: real API create, purchase, claim, cancel and repeated requests");
 }
}
