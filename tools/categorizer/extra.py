"""Extra training rows that fix systematic gaps found in the first evaluation round.

All rows are generated from general Indian-commerce knowledge (vocabulary lists below), never
copied from a test set:
  * OTHER: names that don't reveal what is sold (generic "X Enterprises/Traders"), payment
    gateways / aggregators and QR-code handles, so the model can say "can't tell".
  * "Hotel" in India is usually a restaurant: "Hotel X Veg/Meals/Bhavan" → FOOD,
    "Hotel X Residency/Lodge/Inn" → TRAVEL.
  * General / departmental / provision / fruit stores → GROCERIES.
  * More PEOPLE variety (Md/Mohd, Devi, initials, NE and South Indian names).
"""
import random

R = random.Random(4242)

PREFIX = ["", "", "Sri ", "Shri ", "Shree ", "Jai ", "Om ", "New ", "Sai ", "Maa ", "Jay ", "Royal ", "Super ", "Star ",
          "Krishna ", "Ganesh ", "Laxmi ", "Durga ", "Balaji ", "Hanuman ", "Mahadev ", "Ambika ", "Bhavani ", "Murugan ",
          "Venkateswara ", "Annapoorna ", "Siddhi ", "Vinayaka ", "Gurukrupa ", "Matoshree ", "Bismillah ", "Al ", "Noor ",
          "Khalsa ", "Waheguru ", "St Mary ", "Bethel ", "Golden ", "Silver ", "Diamond ", "Global ", "National ", "Universal ",
          "Modern ", "City ", "Metro ", "Bharat ", "Hind ", "India ", "Ashirwad ", "Shubh ", "Mangal ", "Kamdhenu ", "Ekta "]
CORE = ["Ram", "Shyam", "Mohan", "Rajesh", "Anand", "Kiran", "Vijay", "Ajay", "Sunil", "Deepak", "Manoj", "Rakesh", "Ravi",
        "Suresh", "Prakash", "Ashok", "Mahesh", "Dinesh", "Ganesh", "Hari", "Krishna", "Balaji", "Lakshmi", "Saraswati",
        "Shiv", "Shakti", "Amba", "Jyoti", "Sagar", "Kamal", "Pawan", "Neel", "Akash", "Prem", "Raj", "Dev", "Om", "Sai",
        "Rama", "Venkat", "Murali", "Arjun", "Imran", "Salim", "Farhan", "Joseph", "Thomas", "Singh", "Kaur", "Gill",
        "Patel", "Shah", "Mehta", "Jain", "Agarwal", "Gupta", "Bansal", "Reddy", "Naidu", "Rao", "Iyer", "Nair", "Menon",
        "Das", "Ghosh", "Bose", "Roy", "Sen", "Saikia", "Bora", "Lal", "Kumar", "Verma", "Yadav", "Khan", "Ansari",
        "AB", "RK", "SK", "MK", "JK", "PK", "VR", "SR", "KP", "NB", "ABC", "XYZ", "A1", "Sunrise", "Sunshine", "Rainbow",
        "Lotus", "Orchid", "Pearl", "Crystal", "Eagle", "Tiger", "Lion", "Phoenix", "Unique", "Perfect", "Prime", "Elite"]
GENERIC = ["Enterprises", "Enterprise", "Traders", "Trading Co", "Trading Company", "Agencies", "Agency", "Associates",
           "Services", "Solutions", "Industries", "Corporation", "Corp", "& Co", "& Company", "& Sons", "Brothers", "Bros",
           "Ventures", "Group", "International", "Overseas", "Impex", "Exports", "Imports", "Marketing", "Sales",
           "Sales Corporation", "Distributors", "Suppliers", "Works", "Concepts", "Creations", "Innovations", "Systems",
           "Technologies", "Infotech", "Consultants", "Holdings", "Commercial", "Business Solutions", "Pvt Ltd", "LLP",
           "Private Limited", "India Pvt Ltd", "Ltd"]
GATEWAYS = ["Razorpay", "Razorpay Payments", "RAZORPAY SOFTWARE PVT LTD", "PayU", "PAYU PAYMENTS PVT LTD", "PayU India",
            "Cashfree", "CASHFREE PAYMENTS INDIA", "CCAvenue", "CC AVENUES", "Infibeam Avenues", "BillDesk Merchant",
            "BharatPe", "BHARATPE MERCHANT", "Bharat Pe", "Paytm Merchant", "PAYTM MERCHANT PAYMENT", "One97 Communications",
            "PhonePe Merchant", "PHONEPE PVT LTD", "Pine Labs", "PINELABS", "Mswipe", "Ezetap", "Instamojo", "Juspay",
            "Easebuzz", "PayGlocal", "Atom Technologies", "Worldline ePayments", "Airpay", "Paysharp", "Zaakpay",
            "Mobikwik Merchant", "Google Pay Merchant", "Amazon Pay Merchant", "Payment Gateway", "Merchant Payment",
            "UPI Merchant", "Online Payment", "POS Merchant", "Digital Merchant", "QR Payment", "Merchant QR"]


def noise(s):
    r = R.random()
    if r < 0.4:
        s = s.upper()
    elif r < 0.5:
        s = s.lower()
    if R.random() < 0.12 and len(s) > 22:
        s = s[:R.randint(18, 25)].rstrip()
    if R.random() < 0.1:
        s = "M/S " + s
    return s


def other_rows():
    rows = set()
    while len(rows) < 900:
        name = (R.choice(PREFIX) + R.choice(CORE) + " " + R.choice(GENERIC)).strip()
        if R.random() < 0.15:
            name = R.choice(CORE) + " " + R.choice(CORE) + " " + R.choice(GENERIC)
        rows.add(noise(name))
    for g in GATEWAYS:
        rows.add(g)
        rows.add(g.upper())
        rows.add(g + " " + str(R.randint(100, 99999)))
    handles = ["ybl", "paytm", "okaxis", "okhdfcbank", "okicici", "oksbi", "ibl", "axl", "apl", "upi"]
    for _ in range(250):
        h = R.choice(handles)
        kind = R.random()
        if kind < 0.3:
            rows.add(f"q{R.randint(10**8, 10**10)}@{h}")
        elif kind < 0.55:
            rows.add(f"paytmqr{R.randint(10**9, 10**12)}@paytm")
        elif kind < 0.7:
            rows.add(f"bharatpe{R.randint(10**8, 10**11)}@{h}")
        elif kind < 0.85:
            rows.add(f"mab{R.randint(10**10, 10**13)}@{h}")
        else:
            rows.add(f"{R.choice(['pos', 'qr', 'merchant', 'mer', 'gpay'])}{R.randint(10**6, 10**10)}@{h}")
    return [(r, "OTHER") for r in rows]


FOOD_HOTEL_TAIL = ["Veg", "Pure Veg", "Veg Restaurant", "Meals", "Family Restaurant", "Bhavan", "Bhawan", "Thali",
                   "Spice", "Biryani", "Idli", "Dosa Corner", "Tiffins", "Udupi", "Sagar", "Dhaba", "Non Veg",
                   "Restaurant", "Fast Food", "Military Hotel", "Mess", "Snacks", "Chinese", "Punjabi", "Rasoi",
                   "Bhojanalaya", "Annapurna", "Kitchen", "Grand Restaurant", "Darbar", "Chaat", "Vihar", "Ruchi",
                   "Kamat", "Sweets & Restaurant", "Family Dhaba", "Hotel & Restaurant"]
TRAVEL_HOTEL_TAIL = ["Residency", "Lodge", "Lodging", "Inn", "Suites", "Comforts", "Regency", "Stay", "Stays",
                     "Guest House", "Grand", "International", "Palace", "Resorts", "Retreat", "Heritage", "Continental",
                     "Plaza Hotel", "Boarding & Lodging", "Holiday Home", "Homestay", "Rooms"]
PLACES = ["Annapurna", "Sagar", "Anand", "Krishna", "Ganga", "Kaveri", "Shree Ram", "Saravana", "Udupi", "Madras",
          "Mysore", "Malabar", "Kerala", "Andhra", "Punjab", "Rajasthan", "Gujarat", "Bengal", "Konkan", "Goa", "Delhi",
          "Bombay", "Kolkata", "Hyderabad", "Mangala", "Ambika", "Vaishali", "Swagath", "Rajdhani", "Moti Mahal",
          "Sangam", "Ashoka", "Kamat", "Shanti", "Prakash", "Pooja", "Gokul", "Vrindavan", "Arya", "Darshan", "Sea View",
          "Hill View", "Lake View", "Blue Moon", "Sunrise", "Paradise", "Royal", "Taj", "Kohinoor", "Aman", "Amrit"]


def hotel_rows():
    rows = []
    for _ in range(450):
        p = R.choice(PLACES)
        if R.random() < 0.55:
            name = R.choice([f"Hotel {p} {R.choice(FOOD_HOTEL_TAIL)}", f"{p} Hotel {R.choice(FOOD_HOTEL_TAIL)}",
                             f"Hotel {p} {R.choice(FOOD_HOTEL_TAIL)} {R.choice(FOOD_HOTEL_TAIL)}", f"New {p} Hotel Veg"])
            rows.append((noise(name), "FOOD"))
        else:
            name = R.choice([f"Hotel {p} {R.choice(TRAVEL_HOTEL_TAIL)}", f"{p} {R.choice(TRAVEL_HOTEL_TAIL)}",
                             f"Hotel {p} {R.choice(TRAVEL_HOTEL_TAIL)} Pvt Ltd"])
            rows.append((noise(name), "TRAVEL"))
    return rows


GROC_TAIL = ["General Store", "General Stores", "Gen Store", "Departmental Store", "Department Store", "Dept Store",
             "Provision Store", "Provisions", "Provision Stores", "Kirana Store", "Kirana & General Store", "Super Market",
             "Supermarket", "Super Mart", "Mini Mart", "Fresh Mart", "Fruit Mart", "Fruits & Vegetables", "Sabzi Mandi",
             "Vegetable Shop", "Fruit Centre", "Dairy", "Milk Centre", "Milk Booth", "Grocery", "Groceries", "Daily Needs",
             "Daily Mart", "Value Mart", "Bazaar", "Ration Store", "Stores", "Maligai", "Angadi", "Kirana Bhandar",
             "Anaj Bhandar", "Masala Store", "Dry Fruits", "Eggs Centre", "Chicken Centre", "Mutton Shop", "Fish Market"]


def grocery_rows():
    rows = []
    for _ in range(500):
        name = f"{R.choice(PREFIX)}{R.choice(CORE)} {R.choice(GROC_TAIL)}".strip()
        rows.append((noise(name), "GROCERIES"))
    return rows


FIRST = ["Md", "Mohd", "Mohammed", "Mohammad", "Syed", "Shaikh", "Abdul", "Mohd Abdul", "Kamala", "Sita", "Gita", "Lakshmi",
         "Saraswathi", "Meenakshi", "Parvathi", "Rukmini", "Savitri", "Shanti", "Kavitha", "Lalitha", "Nirmala", "Usha",
         "Rekha", "Asha", "Sunita", "Anita", "Babita", "Pinky", "Guddu", "Pappu", "Bablu", "Raju", "Chotu", "Munna",
         "Lalthan", "Zoram", "Tenzin", "Ngawang", "Thangjam", "Laishram", "Bijoy", "Dipankar", "Partha", "Subhash",
         "Biswajit", "Ramakrishna", "Venkata", "Srinivasa", "Satya", "Naga", "Sai", "Durga", "Gopala", "Raghavendra",
         "Manjunath", "Basavaraj", "Mallikarjun", "Shivakumar", "Kiran", "Praveen", "Harpreet", "Gurpreet", "Jaspreet",
         "Manpreet", "Balwinder", "Kuldeep", "Hardik", "Jignesh", "Bhavesh", "Nilesh", "Chirag", "Rohit", "Amit",
         "Lokesh", "Naveen", "Yogesh", "Hemant", "Pradeep", "Sanjay", "Vinod", "Anil", "Sunil", "Rajendra", "Santosh"]
LAST = ["Devi", "Bai", "Kumari", "Begum", "Khatun", "Bibi", "Alam", "Hussain", "Ahmed", "Ali", "Khan", "Qureshi", "Rizvi",
        "Sundaram", "Subramanian", "Krishnan", "Pillai", "Nair", "Gowda", "Shetty", "Hegde", "Naik", "Patil", "Pawar",
        "Jadhav", "Shinde", "Kale", "Patel", "Desai", "Joshi", "Trivedi", "Mishra", "Tiwari", "Pandey", "Dubey", "Yadav",
        "Chauhan", "Rathore", "Meena", "Gurjar", "Sahu", "Mahato", "Murmu", "Hansda", "Oraon", "Lepcha", "Bhutia",
        "Singh", "Gill", "Sandhu", "Dhillon", "Sidhu", "Boro", "Kalita", "Baruah", "Mondal", "Mandal", "Sarkar", "Paul",
        "Dey", "Mukherjee", "Chatterjee", "Banerjee", "Reddy", "Rao", "Prasad", "Babu", "Raju", "Varma", "Sharma",
        "Gupta", "Agarwal", "Jain", "Bansal", "Goyal", "Mittal", "Malhotra", "Kapoor", "Khanna", "Arora", "Sethi"]


def people_rows():
    rows = set()
    while len(rows) < 700:
        f, l = R.choice(FIRST), R.choice(LAST)
        r = R.random()
        if r < 0.45:
            name = f"{f} {l}"
        elif r < 0.6:
            name = f"{f} {R.choice(FIRST)} {l}"
        elif r < 0.72:
            name = f"{f} {l} {R.choice('ABCDGKMNPRSTV')}"
        elif r < 0.8:
            name = f"{R.choice('ABCDGKMNPRSTV')} {f} {l}"
        elif r < 0.9:
            name = f"{f.lower().replace(' ', '')}{R.choice(['.', '', '_'])}{l.lower()}{R.choice(['', str(R.randint(1, 99)), str(R.randint(1970, 2005))])}@{R.choice(['okaxis', 'okhdfcbank', 'oksbi', 'ybl', 'ibl', 'paytm', 'axl'])}"
        else:
            name = f"{R.choice(['6', '7', '8', '9'])}{R.randint(10**8, 10**9 - 1)}@{R.choice(['ybl', 'paytm', 'axl', 'ibl', 'okaxis'])}"
        rows.add(noise(name) if '@' not in name else name)
    return [(r, "PEOPLE") for r in rows]


def rows():
    out = other_rows() + hotel_rows() + grocery_rows() + people_rows()
    seen, res = set(), []
    for n, c in out:
        k = n.lower()
        if k not in seen:
            seen.add(k)
            res.append((n, c))
    return res


if __name__ == "__main__":
    from collections import Counter
    rs = rows()
    print(len(rs), Counter(c for _, c in rs))
