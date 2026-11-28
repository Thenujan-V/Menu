# SOFTWARE REQUIREMENTS SPECIFICATION (SRS)
## Multi-Tenant QR Restaurant Menu, Ordering & Review SaaS Platform

**Document Type:** Product Requirements & Technical Planning Document  
**Version:** 1.0  
**Status:** Initial Requirements – For Development Planning  
**Product Category:** Multi-Tenant SaaS Web Application  
**Initial Target Market:** Sri Lanka, with international expansion potential

---

# 1. Project Overview

## 1.1 Project Description

The proposed application is a multi-tenant SaaS platform that enables restaurants to create and manage their own digital menus, receive table-based customer orders, and collect customer reviews.

Customers can scan a QR code assigned to their restaurant table and access a mobile-friendly digital menu without installing an application or creating an account.

The digital menu provides detailed food information, photographs, ingredients, allergens, prices, ratings and customer reviews. Customers can add food items to their cart and submit orders directly through the application.

Restaurant staff receive incoming orders through a dedicated order management dashboard. Cashiers can verify, accept, reject and process orders, while customers can follow their order status.

Restaurants can independently register on the SaaS platform and receive their own administration account and branded customer-facing menu.

## 1.2 Business Objectives

The primary objectives are:

1. Replace traditional physical menus with interactive digital menus.
2. Help customers make better food choices through detailed food information and genuine customer reviews.
3. Simplify restaurant ordering processes.
4. Reduce the time restaurant staff spend explaining menu items and manually collecting orders.
5. Provide restaurant owners with a simple menu and order management system.
6. Establish a scalable SaaS business with subscription-based revenue.
7. Provide a foundation for future restaurant management integrations.

## 1.3 Product Scope

The platform consists of four main application areas:

1. SaaS Platform Administration.
2. Restaurant Management Dashboard.
3. Customer-Facing Digital Menu.
4. Restaurant Cashier and Order Management.

These areas will share a common backend and database while maintaining independent access permissions.

## 1.4 MVP Scope

### Included

- Multi-tenant restaurant registration.
- Restaurant authentication and authorization.
- Restaurant profile and branding.
- Food category management.
- Food item management.
- Food images and detailed information.
- Ingredients and allergens.
- Food variants and add-ons.
- Table management.
- Unique table QR generation.
- Customer-facing digital menus.
- Customer cart and checkout.
- Table-based ordering.
- Cashier order management.
- Real-time notifications.
- Order tracking.
- Customer food reviews and photographs.
- Review moderation.
- Basic restaurant analytics.
- SaaS platform administration.

### Excluded from the initial MVP

- Restaurant branch management.
- Full POS replacement.
- Inventory management.
- Delivery management.
- Table reservations.
- Advanced loyalty programmes.
- AI-powered recommendations.
- Native Android and iOS applications.
- Advanced accounting.
- Automated restaurant payment settlements.
- Advanced subscription payment automation.

**Business rule:** Every restaurant registration represents one independent shop. Different physical locations of the same restaurant will initially be registered as separate shops.

---

# 2. System Users and Responsibilities

The application will have four primary user categories.

## 2.1 SaaS Platform Owner / Super Administrator

The platform owner manages the entire SaaS ecosystem.

Responsibilities:

- Manage restaurant registrations.
- Manage restaurant accounts.
- Manage subscription plans.
- Monitor platform activity.
- Manage reported reviews.
- Suspend or activate restaurants.
- Monitor system health and usage.
- Manage global configurations.

## 2.2 Restaurant Owner / Administrator

The restaurant owner manages an individual restaurant.

Responsibilities:

- Manage restaurant information.
- Configure restaurant branding.
- Manage food categories.
- Manage food items and prices.
- Manage food availability.
- Create restaurant tables.
- Generate QR codes.
- Manage restaurant staff.
- Monitor orders.
- Manage customer reviews.
- View basic analytics.

## 2.3 Restaurant Staff

Different staff members have different responsibilities.

### Restaurant Manager

- Manage menu items.
- Manage categories.
- Manage tables and QR codes.
- View and manage orders.
- Manage customer reviews.
- View reports.

### Cashier

- Receive new orders.
- Verify customer orders.
- Accept or reject orders.
- Manage order statuses.
- Prepare bill summaries.
- Record payment status.

### Kitchen Staff (optional MVP role)

- View accepted orders.
- View item customizations.
- View special instructions.
- Update preparation status.
- Mark food as ready.

## 2.4 Customer

Customers use the public restaurant menu.

Responsibilities and capabilities:

- Scan table QR codes.
- Browse menus.
- Search food items.
- View food details.
- Read customer reviews.
- Upload reviews and photographs after eligible purchases.
- Add food to cart.
- Customize food.
- Submit orders.
- Track order status.
- Request waiter assistance.
- Request the bill.

Customers should not be required to register just to browse the menu or submit a normal dine-in order.

---

# 3. Complete Application Workflow

This section defines the end-to-end workflow across all application users.

## 3.1 SaaS Owner Workflow

### Step 1: Access the platform

The SaaS administrator accesses the administration portal using secure credentials.

### Step 2: Manage restaurant registration

Restaurants can register independently through the public registration page.

The SaaS administrator can:

- View registered restaurants.
- Review restaurant details.
- Approve or reject registrations if approval is enabled.
- Activate or deactivate accounts.
- View registration dates.
- View subscription status.

### Step 3: Manage subscriptions

The platform administrator can:

- Create subscription plans.
- Define monthly and annual prices.
- Configure plan limitations.
- Assign plans to restaurants.
- Activate trials.
- Suspend expired subscriptions.
- View subscription history.

### Step 4: Monitor platform activity

The administrator can monitor:

- Total registered restaurants.
- Active restaurants.
- Suspended restaurants.
- Total orders across the platform.
- Platform usage.
- Subscription revenue records.
- Reported content.

### Step 5: Platform moderation

The administrator can review reported customer reviews, photographs and inappropriate content.

All moderation actions must be recorded.

---

## 3.2 Restaurant Onboarding Workflow

### Step 1: Restaurant registration

The restaurant owner visits the SaaS website and creates an account.

Required information:

- Owner name.
- Email address.
- Password.
- Contact number.
- Restaurant name.
- Restaurant address.

### Step 2: Email verification

The system sends a verification email.

The account should not be fully activated until the required verification process is completed.

### Step 3: Restaurant profile configuration

The owner configures:

- Restaurant name.
- Restaurant logo.
- Cover photograph.
- Description.
- Contact details.
- Address.
- Opening hours.
- Currency.
- Supported language.
- Service charge settings.
- Tax settings.
- Online ordering availability.

### Step 4: Restaurant branding

The system generates a unique public restaurant URL.

Example:

`https://platform.com/restaurant/abc-cafe`

The restaurant owner can preview the customer-facing website.

### Step 5: Create menu categories

The restaurant creates categories such as:

- Starters.
- Main dishes.
- Desserts.
- Beverages.
- Special offers.

### Step 6: Add food items

The restaurant adds food details, images, prices, ingredients, allergens and customization options.

### Step 7: Create tables

The restaurant creates physical tables.

Example:

- Table 01.
- Table 02.
- Table 03.

### Step 8: Generate QR codes

The system generates a unique QR code for every table.

The restaurant can:

- Preview QR codes.
- Download QR codes.
- Print QR codes.
- Regenerate QR codes.
- Activate or deactivate QR codes.

### Step 9: Publish the restaurant menu

Once the required information is configured, the restaurant publishes its menu.

The restaurant is now ready to receive customer visits and orders.

---

## 3.3 Customer Dining Workflow

### Step 1: Customer enters the restaurant

The customer chooses an available table.

### Step 2: Customer scans the QR code

The customer scans the QR code using their smartphone camera.

The QR code opens the restaurant's public menu.

The backend validates:

- Restaurant identity.
- Table identity.
- QR token validity.
- Table status.
- Restaurant status.

### Step 3: Dining session handling

If the table already has an active dining session, the customer joins that session.

Otherwise, the system creates a new dining session.

A separate customer session is created for the scanning device.

### Step 4: Browse the digital menu

The customer can:

- View categories.
- Search food.
- View featured food.
- View popular food.
- View food images.
- View food descriptions.
- View ingredients.
- View allergens.
- View prices.
- View customer ratings.
- Read customer reviews.

### Step 5: Explore food details

The customer opens a food item.

The system displays:

- Food photographs.
- Food description.
- Ingredients.
- Allergens.
- Spice level.
- Portion size.
- Preparation time.
- Available variants.
- Available add-ons.
- Average rating.
- Customer photographs.
- Customer reviews.

### Step 6: Add food to cart

The customer selects:

- Food variant.
- Add-ons.
- Quantity.
- Special instructions.

The selected item is added to the customer's cart.

### Step 7: Checkout

The system displays:

- Selected items.
- Quantities.
- Customizations.
- Subtotal.
- Applicable taxes.
- Service charges.
- Final amount.

The customer confirms the order.

### Step 8: Submit order

The backend validates:

- Active restaurant.
- Valid dining session.
- Valid table.
- Food availability.
- Current food prices.
- Add-on availability.
- Quantity restrictions.
- Order total.

The system creates an order and returns a unique order number.

### Step 9: Cashier notification

The cashier receives a real-time notification.

The order appears in the pending orders dashboard.

### Step 10: Order verification

The cashier reviews the order and can:

- Accept.
- Reject with a reason.

If accepted, the order proceeds to preparation.

If rejected, the customer receives the rejection status and reason.

### Step 11: Food preparation

The order status changes:

- Accepted.
- Preparing.
- Ready.
- Served.
- Completed.

Customers can follow these updates through their order page.

### Step 12: Payment and completion

The restaurant handles the payment through its existing cashier process.

The cashier records the payment status.

The order is completed after the restaurant confirms the required completion conditions.

### Step 13: Customer review

The customer can review individual food items from the completed order.

The system verifies the purchase before allowing the review.

The customer can submit:

- Star rating.
- Written feedback.
- Food photographs.

The review becomes visible according to the restaurant's review publication and moderation rules.

---

# 4. Functional Requirements

## 4.1 SaaS Platform Administration

| ID | Requirement | Priority |
|---|---|---|
| SA-01 | Super admin authentication | Must |
| SA-02 | View all restaurants | Must |
| SA-03 | View restaurant details | Must |
| SA-04 | Activate/deactivate restaurants | Must |
| SA-05 | Approve restaurant registrations | Should |
| SA-06 | Manage subscription plans | Should |
| SA-07 | Assign subscription plans | Should |
| SA-08 | View platform statistics | Should |
| SA-09 | View platform-wide order statistics | Should |
| SA-10 | Manage reported reviews | Must |
| SA-11 | Manage reported images | Should |
| SA-12 | Maintain admin audit logs | Must |

## 4.2 Authentication and Authorization

| ID | Requirement | Priority |
|---|---|---|
| AU-01 | Restaurant owner registration | Must |
| AU-02 | Login/logout | Must |
| AU-03 | Email verification | Must |
| AU-04 | Password reset | Must |
| AU-05 | Role-based access control | Must |
| AU-06 | Staff account creation | Must |
| AU-07 | Staff account activation/deactivation | Must |
| AU-08 | Restrict restaurant data access | Must |
| AU-09 | Secure customer sessions | Must |

## 4.3 Restaurant Management

| ID | Requirement | Priority |
|---|---|---|
| RE-01 | Create restaurant profile | Must |
| RE-02 | Update restaurant information | Must |
| RE-03 | Upload restaurant logo | Must |
| RE-04 | Upload cover image | Must |
| RE-05 | Configure opening hours | Must |
| RE-06 | Configure currency | Must |
| RE-07 | Configure language | Should |
| RE-08 | Configure taxes and service charges | Must |
| RE-09 | Configure public restaurant URL | Must |
| RE-10 | Publish/unpublish restaurant menu | Must |

## 4.4 Menu and Food Management

| ID | Requirement | Priority |
|---|---|---|
| ME-01 | Create food categories | Must |
| ME-02 | Update categories | Must |
| ME-03 | Delete categories | Must |
| ME-04 | Change category display order | Must |
| ME-05 | Create food items | Must |
| ME-06 | Update food items | Must |
| ME-07 | Delete/archive food items | Must |
| ME-08 | Upload multiple food images | Must |
| ME-09 | Add food descriptions | Must |
| ME-10 | Manage ingredients | Must |
| ME-11 | Manage allergens | Must |
| ME-12 | Manage dietary labels | Should |
| ME-13 | Configure food variants | Must |
| ME-14 | Configure add-ons | Must |
| ME-15 | Manage food availability | Must |
| ME-16 | Mark featured food | Should |
| ME-17 | Mark best-selling food | Should |
| ME-18 | Configure preparation time | Should |
| ME-19 | Search and filter food items | Should |

## 4.5 Table and QR Management

| ID | Requirement | Priority |
|---|---|---|
| QR-01 | Create restaurant tables | Must |
| QR-02 | Update table information | Must |
| QR-03 | Activate/deactivate tables | Must |
| QR-04 | Generate unique QR tokens | Must |
| QR-05 | Generate QR images | Must |
| QR-06 | Download QR codes | Must |
| QR-07 | Regenerate QR codes | Must |
| QR-08 | Validate scanned QR tokens | Must |
| QR-09 | Associate QR with restaurant and table | Must |
| QR-10 | Handle active dining sessions | Must |
| QR-11 | Support concurrent customer scans | Must |
| QR-12 | Prevent unauthorized table/session operations | Must |

## 4.6 Customer Menu

| ID | Requirement | Priority |
|---|---|---|
| CU-01 | Open menu through QR | Must |
| CU-02 | Open menu through restaurant URL | Must |
| CU-03 | Display restaurant information | Must |
| CU-04 | Display food categories | Must |
| CU-05 | Display food images | Must |
| CU-06 | Display food details | Must |
| CU-07 | Search food | Must |
| CU-08 | Filter food | Should |
| CU-09 | Display customer ratings | Must |
| CU-10 | Display customer reviews | Must |
| CU-11 | Display review photographs | Must |
| CU-12 | Display featured items | Should |
| CU-13 | Display food recommendations | Should |
| CU-14 | Display availability | Must |
| CU-15 | Support mobile responsiveness | Must |

## 4.7 Cart and Ordering

| ID | Requirement | Priority |
|---|---|---|
| OR-01 | Add food to cart | Must |
| OR-02 | Update quantities | Must |
| OR-03 | Remove cart items | Must |
| OR-04 | Select food variants | Must |
| OR-05 | Select add-ons | Must |
| OR-06 | Add special instructions | Must |
| OR-07 | Calculate order total | Must |
| OR-08 | Validate food availability | Must |
| OR-09 | Validate current prices | Must |
| OR-10 | Submit order | Must |
| OR-11 | Generate unique order number | Must |
| OR-12 | Prevent duplicate order submissions | Must |
| OR-13 | View order history within dining session | Must |
| OR-14 | Request waiter assistance | Should |
| OR-15 | Request bill | Should |

## 4.8 Cashier and Order Management

| ID | Requirement | Priority |
|---|---|---|
| CA-01 | View pending orders | Must |
| CA-02 | Receive new order notifications | Must |
| CA-03 | View order details | Must |
| CA-04 | Accept orders | Must |
| CA-05 | Reject orders with reasons | Must |
| CA-06 | Update order statuses | Must |
| CA-07 | Search orders | Must |
| CA-08 | Filter orders | Must |
| CA-09 | View order history | Must |
| CA-10 | View table information | Must |
| CA-11 | View dining session orders | Must |
| CA-12 | Record payment status | Must |
| CA-13 | Generate bill summary | Must |
| CA-14 | Print bill/receipt | Should |

## 4.9 Reviews and Ratings

| ID | Requirement | Priority |
|---|---|---|
| RV-01 | Submit food rating | Must |
| RV-02 | Submit written review | Must |
| RV-03 | Upload review photographs | Must |
| RV-04 | Validate eligible completed order | Must |
| RV-05 | Prevent duplicate reviews | Must |
| RV-06 | Calculate average rating | Must |
| RV-07 | Display review count | Must |
| RV-08 | Filter reviews | Should |
| RV-09 | Sort reviews | Should |
| RV-10 | Mark reviews helpful | Could |
| RV-11 | Restaurant response | Should |
| RV-12 | Report inappropriate reviews | Must |
| RV-13 | Review moderation | Must |

## 4.10 Notifications

| ID | Requirement | Priority |
|---|---|---|
| NT-01 | Notify cashier of new orders | Must |
| NT-02 | Notify customer of order acceptance | Must |
| NT-03 | Notify customer of rejection | Must |
| NT-04 | Notify customer of order status updates | Must |
| NT-05 | Notify staff of new orders | Must |
| NT-06 | Maintain notification history | Must |
| NT-07 | Support reconnection and missed-event recovery | Must |

## 4.11 Analytics

| ID | Requirement | Priority |
|---|---|---|
| AN-01 | Today's order count | Must |
| AN-02 | Today's sales | Must |
| AN-03 | Pending order count | Must |
| AN-04 | Completed order count | Must |
| AN-05 | Most ordered items | Should |
| AN-06 | Highest-rated items | Should |
| AN-07 | Lowest-rated items | Should |
| AN-08 | Review statistics | Should |
| AN-09 | Date-based reports | Should |

---

# 5. Critical QR Code and Concurrent Dining Architecture

This is one of the most important sections of the technical design.

A table QR code must support multiple customers scanning it simultaneously without creating duplicate sessions, mixing customer carts or losing orders.

## 5.1 Core design principles

The system must maintain four separate concepts.

### A. Restaurant Table

Represents the physical restaurant table.

Example: Table 05.

### B. QR Code

Represents the permanent or replaceable digital identifier assigned to Table 05.

### C. Dining Session

Represents a particular group of customers occupying the table during one dining visit.

### D. Customer Session

Represents an individual customer's browsing/order session on their device.

An order belongs to a dining session, while its submission is associated with an individual customer session.

This allows several customers to order independently while remaining associated with the same table visit.

## 5.2 Recommended QR URL

Example:

`https://platform.com/r/abc-cafe/t/{qr-token}`

The QR token should be generated using a cryptographically secure random generator.

Do not use simple table IDs such as:

`/restaurant/1/table/5`

The QR token identifies the table but does not grant administrative access or prove that a customer is physically present.

## 5.3 Concurrent QR scanning scenario

Consider this situation:

- Restaurant ABC has Table 05.
- Customer A scans its QR code.
- Customer B scans the same QR code at almost exactly the same time.
- Customer C scans it a few seconds later.

The system must not create three independent dining sessions.

Expected behaviour:

1. All three QR requests validate against the same table.
2. The backend checks for an active dining session.
3. If one exists, all three customer devices join that session.
4. If one does not exist, only one new active session is created.
5. All customer devices receive their own customer-session identifiers.
6. Each customer maintains an independent cart.
7. Each submitted order belongs to the same dining session.
8. The cashier can see all orders associated with Table 05.

## 5.4 How to prevent duplicate dining sessions

This must be enforced at the database level.

Recommended approach:

- Use a database transaction.
- Lock the restaurant table row when creating a session.
- Check for an active session inside the transaction.
- Create a session only if one does not exist.
- Enforce a database uniqueness constraint ensuring no more than one active dining session per table.

For PostgreSQL, a partial unique index is one suitable option:

`UNIQUE (table_id) WHERE status = 'ACTIVE'`

The exact implementation should account for soft deletion and session status transitions.

Do not rely only on frontend checks or Java synchronized methods. Those cannot guarantee correctness across multiple application instances.

## 5.5 Independent customer carts

A shared table must not automatically mean a shared cart.

Example:

Table 05 has three customers.

| Customer | Cart |
|---|---|
| Customer A | Chicken Kottu + Juice |
| Customer B | Burger + Fries |
| Customer C | Seafood Rice |

When Customer A submits an order, Customer B and C must not have their carts cleared.

Recommended behaviour:

- Each device has its own customer session.
- Each customer session has an independent cart.
- Each submitted order has its own order number.
- All orders are linked to the same dining session.
- The cashier sees a combined table/session view.

## 5.6 Individual orders versus shared table order

For the MVP, I recommend separate orders under one dining session.

Example:

Dining Session DS-1001 – Table 05.

| Order | Customer | Amount |
|---|---|---:|
| ORD-1001 | Customer A | LKR 1,500 |
| ORD-1002 | Customer B | LKR 2,200 |
| ORD-1003 | Customer C | LKR 1,800 |

Total table amount: LKR 5,500.

This is easier to implement and provides better traceability.

A consolidated table bill can be generated from all eligible orders in the dining session.

However, split payment and individual bill settlement should be treated as a later feature.

## 5.7 Dining session lifecycle

Recommended statuses:

- ACTIVE
- CLOSING
- CLOSED
- EXPIRED

Recommended lifecycle:

1. Customer scans QR.
2. System creates or joins active session.
3. Customer submits orders.
4. Cashier manages orders.
5. Customers request the bill.
6. Cashier reviews all session orders.
7. Payments are recorded.
8. Staff closes the dining session.
9. New customers can start another session at that table.

**Important:** Never close a dining session merely because a customer closes the browser or disconnects from the internet.

A dining session must be closed through an authorized staff action or a carefully controlled operational policy.

## 5.8 Customer leaving before session closure

Scenario:

Customer A leaves Table 05, but the cashier forgets to close the session.

Customer B arrives and scans the same QR.

Potential problem: Customer B may join Customer A's previous dining session.

Solutions:

- Provide an explicit cashier action to close the dining session.
- Display active sessions and table occupancy on the cashier dashboard.
- Provide a staff-controlled "Start new dining session" action with safeguards.
- Require confirmation if unpaid orders exist.
- Never silently discard outstanding orders.
- Allow authorized staff to move outstanding orders or resolve the session before closure.

For the MVP, manual session closure is safer than relying on automatic timeouts.

## 5.9 QR copied or scanned remotely

A QR code can be photographed and shared.

A customer could scan it from outside the restaurant and attempt to submit orders.

A static QR code cannot prove physical presence.

Possible protections:

- Restaurant-specific table tokens.
- Rate limiting.
- Customer-session validation.
- Cashier order verification.
- Optional table PIN.
- Staff approval before kitchen preparation.

For the MVP, cashier verification is the primary protection.

An optional table PIN can be introduced later.

## 5.10 QR code regeneration

When a QR code is regenerated:

- The old token becomes invalid.
- The new token is associated with the same table.
- Existing dining sessions remain intact.
- Existing orders remain intact.
- Previously opened customer sessions should not gain additional privileges.
- Old QR scans should display an invalid QR message.

## 5.11 QR failure scenarios

| Scenario | Expected system behaviour |
|---|---|
| Invalid QR token | Display invalid QR message |
| Deleted table | Prevent new dining sessions |
| Disabled table | Display unavailable message |
| Suspended restaurant | Disable ordering |
| Unpublished restaurant | Do not expose public menu |
| QR regenerated | Reject old token |
| Multiple simultaneous scans | Join one active session |
| Customer refreshes page | Restore valid customer session |
| Customer scans using another phone | Create another customer session |
| Internet disconnects | Preserve local cart where possible |
| Customer leaves browser open | Do not automatically close dining session |
| Old session remains active | Require staff resolution before reuse |

---

# 6. Ordering Edge Cases and Failure Handling

## 6.1 Duplicate order submissions

Scenario:

A customer clicks Submit Order several times because the application is slow.

Expected behaviour:

- One logical order should be created.
- Use an idempotency key for order submission.
- Repeated requests with the same key should return the existing order.
- The frontend should disable repeated submission while processing.
- A failed response should not cause a second order.

## 6.2 Food becomes unavailable during checkout

Scenario:

Customer adds a food item to the cart. Before submitting, the restaurant marks it unavailable.

Expected behaviour:

- Backend checks availability at checkout.
- Order submission is rejected or the unavailable item is excluded only after explicit customer confirmation.
- Customer sees a clear message.
- The original cart is not silently modified.

## 6.3 Food price changes

Scenario:

Customer adds a food item for LKR 1,000. Restaurant changes its price to LKR 1,200.

Expected behaviour:

- Backend validates the current price.
- Customer is informed of the price change.
- Customer must confirm the updated total before submission.
- Order records preserve the final accepted price.

## 6.4 Restaurant closes during an active session

Expected behaviour:

- Existing orders remain accessible.
- New orders follow restaurant closing and ordering policies.
- Restaurant can configure whether orders are accepted near closing time.
- Customers receive a clear notification.

## 6.5 Cashier does not receive notifications

WebSocket delivery cannot be the only mechanism for order processing.

Expected behaviour:

- Orders are saved in PostgreSQL first.
- Notifications are sent after successful persistence.
- Cashier dashboard retrieves pending orders from the backend.
- Reconnection triggers synchronization.
- Missed notifications do not cause missed orders.

## 6.6 Cashier accidentally rejects an order

Expected behaviour:

- Rejection requires confirmation.
- A rejection reason is recorded.
- Customer is notified.
- Rejected orders remain in history.
- Financial adjustments, if any, are handled separately.

## 6.7 Cashier accepts an order twice

Expected behaviour:

- Status transitions are validated.
- Repeated acceptance requests are idempotent.
- Only valid state transitions are permitted.
- Status history is recorded once per successful transition.

## 6.8 Customer disconnects after checkout

Scenario:

Order submission succeeds, but the response never reaches the customer's device.

Expected behaviour:

- The order remains persisted.
- Customer can recover the order using the existing customer session.
- Retrying the submission uses the same idempotency key.
- The system must not create a duplicate order.

---

# 7. Review and Rating Edge Cases

1. Customer cannot review food that was never purchased.
2. Customer cannot submit verified reviews for rejected or cancelled orders.
3. Customer cannot review the same order item repeatedly to increase ratings.
4. Customer may edit an eligible review according to the configured editing policy.
5. Restaurant owners cannot alter customer ratings.
6. Restaurant owners cannot silently delete negative reviews.
7. Inappropriate images can be reported and moderated.
8. Reviews remain associated with historical food information if the food item is later archived.
9. Review calculations must exclude removed or invalidated reviews.
10. Rating updates must be consistent when several reviews are submitted simultaneously.
11. The system must protect against automated fake-review submissions.
12. A customer who ordered multiple food items should be able to review each eligible item independently.

Recommended rating calculation:

Average rating = Sum of valid ratings / Number of valid ratings.

For the MVP, use a simple arithmetic average and display the number of reviews beside the rating.

---

# 8. Database and Entity Requirements

The proposed database will use PostgreSQL.

## 8.1 Core entities

| Entity | Responsibility |
|---|---|
| Restaurant | Restaurant account |
| User | Platform users |
| RestaurantUser | User-to-restaurant membership |
| Role | Role definitions |
| Permission | Authorization rules |
| SubscriptionPlan | SaaS plan |
| Subscription | Restaurant subscription |
| FoodCategory | Menu categories |
| FoodItem | Food details |
| FoodImage | Food photographs |
| Ingredient | Ingredients |
| Allergen | Allergen definitions |
| FoodItemIngredient | Food ingredient relationships |
| FoodItemAllergen | Food allergen relationships |
| FoodVariant | Size and variant information |
| AddonGroup | Customization groups |
| Addon | Extra options |
| RestaurantTable | Physical tables |
| TableQRCode | QR token information |
| DiningSession | Table visit |
| CustomerSession | Individual customer device session |
| Cart | Individual customer cart |
| CartItem | Cart entries |
| Customer | Optional customer profile |
| Order | Order header |
| OrderItem | Ordered items |
| OrderItemAddon | Ordered add-ons |
| OrderStatusHistory | Status history |
| Payment | Payment records |
| Review | Food reviews |
| ReviewImage | Review photographs |
| Notification | Notification records |
| AuditLog | Important system activities |

## 8.2 Important relationships

- One restaurant has many categories.
- One restaurant has many food items.
- One category has many food items.
- One food item has many images.
- One food item has many variants and add-ons.
- One restaurant has many tables.
- One table has multiple historical dining sessions.
- One table has at most one active dining session.
- One dining session has many customer sessions.
- One dining session has many orders.
- One customer session can submit multiple orders.
- One order has multiple order items.
- One eligible order item can receive one verified review.
- One review can have multiple images.

## 8.3 Historical data preservation

Orders must preserve snapshots of:

- Food name.
- Food description where required for receipts.
- Selected variant.
- Selected add-ons.
- Item price.
- Add-on prices.
- Quantity.
- Tax and service charges.
- Final amount.

Changing or deleting a menu item must never change historical orders.

---

# 9. Non-Functional Requirements

| Category | Requirement |
|---|---|
| Security | Secure authentication and authorization |
| Multi-tenancy | Strict restaurant-level data isolation |
| Performance | Fast customer menu loading |
| Scalability | Support increasing restaurants and concurrent customers |
| Availability | Reliable public menu access |
| Reliability | No lost orders after successful submission |
| Usability | Simple mobile-first interface |
| Responsiveness | Support mobile, tablet and desktop |
| Maintainability | Modular backend architecture |
| Data integrity | Transactional order and session operations |
| Privacy | Minimize customer information collection |
| Backup | Scheduled database backups |
| Monitoring | Application logs and health checks |
| Auditability | Record sensitive business operations |

Initial performance targets to validate during testing:

- Public menu API: target p95 response under 500 ms under normal test load.
- Order submission: target p95 response under 1 second, excluding external dependencies.
- QR scan to usable menu: target under 3 seconds on a reasonable mobile connection.
- No duplicate orders during retry and concurrency testing.
- No cross-tenant data access.

These are engineering targets, not guaranteed production performance.

---

# 10. Recommended Technical Architecture

## 10.1 Architecture style

Use a Modular Monolith.

Do not start with microservices.

Recommended backend modules:

1. Authentication.
2. Tenant management.
3. Restaurant management.
4. Menu management.
5. Table and QR management.
6. Dining sessions.
7. Customer sessions.
8. Cart management.
9. Order management.
10. Review management.
11. Notification management.
12. Payment records.
13. Subscription management.
14. Analytics.
15. Audit logging.

## 10.2 Technology stack

| Component | Technology |
|---|---|
| Backend | Java 21 + Spring Boot 3.x |
| ORM | Spring Data JPA / Hibernate |
| Frontend | Angular or React |
| Database | PostgreSQL |
| Authentication | Spring Security |
| Authorization | RBAC |
| API | REST |
| Real-time | WebSocket |
| Image storage | AWS S3 / Cloudflare R2 |
| QR generation | ZXing |
| API documentation | OpenAPI / Swagger |
| Deployment | Docker |
| Reverse proxy | Nginx |
| CI/CD | GitHub Actions |

Redis can be introduced when caching or distributed coordination requires it. Do not use Redis as the only protection against duplicate dining sessions; enforce session uniqueness in PostgreSQL.

## 10.3 Real-time order architecture

1. Customer submits order.
2. Backend validates the request.
3. Backend saves the order transactionally.
4. An order-created event is recorded.
5. Notification is published.
6. Cashier dashboard receives the event through WebSocket.
7. Cashier dashboard updates its pending order list.
8. Customer receives order status updates.

Use a transactional outbox pattern when implementing reliable event delivery. This prevents a database order from being saved while its notification event is permanently lost.

---

# 11. API Planning

The following endpoints are preliminary API groups.

## Authentication

- POST /api/auth/register
- POST /api/auth/login
- POST /api/auth/logout
- POST /api/auth/verify-email
- POST /api/auth/forgot-password
- POST /api/auth/reset-password

## Restaurant

- POST /api/restaurants
- GET /api/restaurants/me
- PUT /api/restaurants/me
- GET /api/public/restaurants/{slug}

## Menu

- POST /api/categories
- GET /api/categories
- PUT /api/categories/{id}
- DELETE /api/categories/{id}
- POST /api/food-items
- GET /api/food-items
- GET /api/food-items/{id}
- PUT /api/food-items/{id}
- DELETE /api/food-items/{id}

## Tables and QR

- POST /api/tables
- GET /api/tables
- PUT /api/tables/{id}
- POST /api/tables/{id}/qr
- POST /api/tables/{id}/qr/regenerate
- GET /api/public/qr/{token}/resolve

## Dining Sessions

- POST /api/public/dining-sessions/join
- GET /api/public/dining-sessions/current
- GET /api/dining-sessions
- GET /api/dining-sessions/{id}
- POST /api/dining-sessions/{id}/close

## Cart and Orders

- POST /api/public/cart/items
- PUT /api/public/cart/items/{id}
- DELETE /api/public/cart/items/{id}
- GET /api/public/cart
- POST /api/public/orders
- GET /api/public/orders/{id}
- GET /api/orders
- GET /api/orders/{id}
- POST /api/orders/{id}/accept
- POST /api/orders/{id}/reject
- PATCH /api/orders/{id}/status

## Reviews

- POST /api/public/reviews
- GET /api/public/food-items/{id}/reviews
- POST /api/reviews/{id}/report
- POST /api/reviews/{id}/response

## Notifications

- GET /api/notifications
- PATCH /api/notifications/{id}/read

All public endpoints must still validate restaurant, table, customer-session and order relationships. Public access must never mean unrestricted data access.

---

# 12. Subscription and SaaS Business Requirements

Initially, support three configurable plans.

### Starter

- Digital menu.
- QR code generation.
- Basic food management.
- Basic menu analytics.

### Professional

- All Starter features.
- Online ordering.
- Cashier dashboard.
- Reviews and customer photos.
- Order notifications.
- Advanced menu features.

### Enterprise

- All Professional features.
- Higher usage limits.
- Custom branding.
- Additional integrations.
- Priority support.

The platform should support:

- Subscription status.
- Trial period.
- Expiry date.
- Restaurant account status.
- Plan limitations.
- Manual subscription assignment.

Subscription payment automation can be implemented later.

---

# 13. Security Requirements

The following security controls are mandatory:

1. Every restaurant-owned resource must be tenant-scoped.
2. Never trust a restaurant ID received from the frontend as authorization.
3. Customers must not access cashier or administration endpoints.
4. QR tokens must be random and unguessable.
5. QR tokens must not grant staff permissions.
6. Order creation must validate the dining session.
7. Order prices must be calculated on the backend.
8. Use idempotency keys for order submission.
9. Validate uploaded images.
10. Restrict file sizes and file types.
11. Apply rate limits to public APIs.
12. Use secure cookies or appropriately protected customer-session tokens.
13. Use HTTPS.
14. Record sensitive administrative actions.
15. Validate WebSocket authentication and restaurant-level channel authorization.
16. Prevent one restaurant from subscribing to another restaurant's order notifications.
17. Protect against SQL injection, XSS, CSRF and broken access control.
18. Back up production data and test restoration.

---

# 14. Testing Strategy

Testing must cover functional behaviour, security, concurrency and failure recovery.

## 14.1 Multi-tenant tests

- Restaurant A cannot access Restaurant B's categories.
- Restaurant A cannot access Restaurant B's food items.
- Restaurant A cannot access Restaurant B's orders.
- Restaurant A cannot access Restaurant B's reviews management.
- Restaurant A cannot subscribe to Restaurant B's WebSocket events.
- Deactivated staff cannot access protected resources.

## 14.2 QR concurrency tests

Test the following scenarios:

| Test | Expected result |
|---|---|
| 1 customer scans QR | One active session |
| 2 customers scan simultaneously | One active session |
| 10 customers scan simultaneously | One active session |
| 100 customers scan simultaneously | No duplicate active sessions |
| Same customer refreshes | Same customer session where valid |
| Customer scans on another device | Separate customer session |
| Old QR scanned after regeneration | Invalid QR response |
| Disabled table scanned | No new session |
| New customer scans after session closure | New session |
| Customer submits while session is closing | Request rejected safely or handled according to defined closure policy |

## 14.3 Ordering concurrency tests

- Two customers submit orders simultaneously.
- One customer submits the same order repeatedly.
- Multiple customers order the same food item.
- Food becomes unavailable during checkout.
- Food price changes during checkout.
- Cashier accepts an order while another staff member rejects it.
- Two cashiers attempt the same status transition.
- Customer disconnects during order submission.
- Customer reconnects after successful submission.

## 14.4 Review tests

- Review an eligible completed order item.
- Review an unpurchased item.
- Review a cancelled order.
- Submit duplicate reviews.
- Upload oversized images.
- Submit invalid image formats.
- Report a review.
- Restaurant responds to a review.
- Multiple reviews update ratings simultaneously.

## 14.5 Failure recovery tests

- PostgreSQL temporarily unavailable.
- WebSocket disconnects.
- Application restarts during an order operation.
- Image upload fails.
- Customer internet disconnects.
- Cashier browser refreshes.
- Notification delivery fails.
- Restaurant account becomes suspended during an active dining session.

---

# 15. Project Development Roadmap

The development should follow dependency order rather than developing every module independently.

| Phase | Work | Estimated duration |
|---|---|---|
| 1 | Requirements, UX and architecture | 1–2 weeks |
| 2 | Authentication and multi-tenancy | 1–2 weeks |
| 3 | Restaurant and menu management | 2 weeks |
| 4 | Table, QR and dining sessions | 1–2 weeks |
| 5 | Customer menu and food details | 2 weeks |
| 6 | Cart and order management | 2 weeks |
| 7 | Cashier dashboard and notifications | 1–2 weeks |
| 8 | Reviews and moderation | 1–2 weeks |
| 9 | Analytics and SaaS administration | 1 week |
| 10 | Integration, security and load testing | 2 weeks |

**Estimated initial delivery: approximately 14–18 weeks**, depending on team size, design complexity and testing effort.

## Development priority

### P0 – Must work before the first pilot

- Authentication.
- Multi-tenant isolation.
- Restaurant onboarding.
- Food and category management.
- QR and table management.
- Concurrent dining-session handling.
- Customer menu.
- Cart and ordering.
- Cashier order management.
- Reliable order persistence.

### P1 – Required for the complete MVP

- Food reviews.
- Customer review photographs.
- Order tracking.
- Real-time notifications.
- Staff permissions.
- Basic analytics.
- SaaS administration.
- Subscription management foundation.

### P2 – Future enhancements

- AI food assistant.
- Smart recommendations.
- Loyalty programme.
- POS integrations.
- Online payment integration.
- Advanced analytics.
- Multiple languages beyond initial support.

---

# 16. Known Risks and Feasibility Assessment

| Area | Risk | Feasibility | Recommendation |
|---|---|---|---|
| Multi-tenancy | Data leakage | High complexity | Enforce tenant isolation centrally |
| QR scanning | Duplicate sessions | Medium complexity | Database transactions and unique constraints |
| Concurrent customers | Cart/order conflicts | Medium complexity | Separate customer sessions and carts |
| Dining session lifecycle | Old customers joining new visits | Medium complexity | Staff-controlled session closure |
| Order submission | Duplicate orders | Medium complexity | Idempotency keys |
| Real-time notifications | Missed orders | Medium complexity | Persistent orders and recovery synchronization |
| Food availability | Stale cart data | Low–medium complexity | Server-side checkout validation |
| Reviews | Fake reviews | Medium complexity | Verified order-based reviews |
| Food photographs | Storage cost and abuse | Low–medium complexity | Object storage and image validation |
| Restaurant adoption | Resistance to changing workflows | Business risk | Simple cashier experience |
| SaaS scaling | Increasing traffic | Manageable | Modular monolith and horizontal scaling when needed |

## Critical architectural decisions

The following decisions should be finalized before implementation:

1. A table can have only one active dining session.
2. Multiple customers can join the same active dining session.
3. Every customer device has an independent customer session and cart.
4. Every submitted order is independent but associated with the dining session.
5. Cashier staff control the closure of dining sessions.
6. Orders must be persisted before notifications are published.
7. Order submission must support idempotency.
8. Historical order data must not depend on mutable menu records.
9. Reviews must be linked to eligible completed order items.
10. Every restaurant-owned operation must enforce tenant isolation.

---

# 17. MVP Completion Definition

The application can be considered ready for its first production pilot when:

- A restaurant can register without developer assistance.
- The restaurant can configure its profile and branding.
- The restaurant can create categories and manage food items.
- The restaurant can create tables and generate QR codes.
- Customers can scan QR codes and browse menus.
- Multiple customers can scan the same table QR simultaneously.
- Concurrent scans cannot create duplicate active dining sessions.
- Multiple customers can place independent orders at one table.
- Cashiers can receive and manage those orders.
- Customers can follow order status.
- Completed orders can receive verified food reviews.
- Customer photographs can be uploaded safely.
- Restaurant data is isolated from other restaurants.
- Order submissions remain safe during retries and network interruptions.
- The system passes security and concurrency tests.
- The platform administrator can manage registered restaurants.

---

# 18. Final Product Direction

The product should be positioned as:

**A Smart Restaurant Menu, Food Discovery and Ordering SaaS Platform.**

Its main competitive advantage should be the combination of:

1. Premium digital menu experience.
2. Detailed food information and photographs.
3. Genuine dish-specific customer reviews.
4. Simple QR-based table ordering.
5. Reliable restaurant order management.

The first release should not attempt to replace every restaurant management system. It should solve the menu discovery and ordering problems exceptionally well.

**Recommended next technical deliverables:**

1. Final database ER diagram and PostgreSQL schema.
2. Detailed frontend screen specifications and navigation structure.
3. Backend module design and complete REST API contract.
4. QR and dining-session concurrency implementation design.
5. Development task breakdown with acceptance criteria.

These documents should be finalized before implementation begins.