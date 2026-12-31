import { PrismaClient, RankTier, CosmeticCategory, CosmeticRarity, UserRole, AdminRole } from '@prisma/client';
import argon2 from 'argon2';

const prisma = new PrismaClient();

const ARGON2_OPTIONS = {
  type: argon2.argon2id,
  memoryCost: 65536,
  timeCost: 3,
  parallelism: 4,
};

async function main() {
  console.log('Seeding DuelArena database...');

  // 1. Game registry entry: Grid Duel
  const gridDuel = await prisma.game.upsert({
    where: { slug: 'grid-duel' },
    update: {},
    create: {
      slug: 'grid-duel',
      name: 'Grid Duel',
      description: 'Connect 5 symbols horizontally, vertically, or diagonally on a 7×7 tactical grid before your opponent does.',
      minPlayers: 2,
      maxPlayers: 2,
      isActive: true,
      defaultConfigJson: {
        boardSize: 7,
        connectLength: 5,
        turnDurationMs: 20000,
        maxConsecutiveMissedTurns: 2,
        bestOf: 1,
      },
    },
  });

  // 2. Active Season
  const now = new Date();
  const seasonStart = new Date(now.getFullYear(), now.getMonth(), 1);
  const seasonEnd = new Date(now.getFullYear(), now.getMonth() + 3, 0, 23, 59, 59);

  const season = await prisma.season.upsert({
    where: { slug: 'season-1' },
    update: { isActive: true },
    create: {
      slug: 'season-1',
      name: 'Season 1: Ignition',
      isActive: true,
      startsAt: seasonStart,
      endsAt: seasonEnd,
    },
  });

  // 3. Achievements
  const achievementsData = [
    { slug: 'first-victory', title: 'First Blood', description: 'Win your first match in Grid Duel.', category: 'MATCHES', icon: 'trophy', coinReward: 100, targetValue: 1 },
    { slug: 'ten-wins', title: 'Tactical Mind', description: 'Win 10 multiplayer or ranked matches.', category: 'MATCHES', icon: 'award', coinReward: 100, targetValue: 10 },
    { slug: 'streak-3', title: 'Hot Streak', description: 'Achieve a 3-game winning streak.', category: 'STREAK', icon: 'flame', coinReward: 100, targetValue: 3 },
    { slug: 'streak-5', title: 'Unstoppable', description: 'Achieve a 5-game winning streak.', category: 'STREAK', icon: 'zap', coinReward: 150, targetValue: 5 },
    { slug: 'beat-hard-ai', title: 'Machine Slayer', description: 'Defeat the Hard or Expert computer opponent.', category: 'AI', icon: 'cpu', coinReward: 100, targetValue: 1 },
    { slug: 'social-player', title: 'Circle of Rivals', description: 'Add your first friend on DuelArena.', category: 'SOCIAL', icon: 'users', coinReward: 100, targetValue: 1 },
    { slug: 'ranked-silver', title: 'Silver Contender', description: 'Reach Silver tier in Ranked Match.', category: 'RANK', icon: 'shield', coinReward: 150, targetValue: 1150 },
    { slug: 'ranked-gold', title: 'Gold Strategist', description: 'Reach Gold tier in Ranked Match.', category: 'RANK', icon: 'crown', coinReward: 200, targetValue: 1350 },
    { slug: 'tutorial-complete', title: 'Arena Ready', description: 'Complete the Grid Duel quick tutorial.', category: 'ONBOARDING', icon: 'book-open', coinReward: 100, targetValue: 1 },
  ];

  for (const a of achievementsData) {
    await prisma.achievement.upsert({
      where: { slug: a.slug },
      update: a,
      create: a,
    });
  }

  // 4. Daily Challenges
  const challengesData = [
    { slug: 'daily-play-2', title: 'Warm Up', description: 'Play 2 matches today in any mode.', metric: 'MATCHES_PLAYED', targetValue: 2, coinReward: 50 },
    { slug: 'daily-win-1', title: 'Daily Victor', description: 'Win 1 match today.', metric: 'MATCHES_WON', targetValue: 1, coinReward: 50 },
    { slug: 'daily-online-1', title: 'Arena Challenger', description: 'Complete 1 online multiplayer match today.', metric: 'ONLINE_PLAYED', targetValue: 1, coinReward: 50 },
  ];

  for (const c of challengesData) {
    await prisma.dailyChallenge.upsert({
      where: { slug: c.slug },
      update: c,
      create: c,
    });
  }

  // 5. Cosmetic Items
  const cosmeticsData = [
    // Default free items
    { slug: 'frame-default', name: 'Slate Ring', description: 'Clean minimalist navy avatar ring.', category: CosmeticCategory.AVATAR_FRAME, rarity: CosmeticRarity.COMMON, priceCoins: 0, isDefault: true, isPremiumOnly: false, previewConfigJson: { borderColor: '#334155', glow: false } },
    { slug: 'board-default', name: 'Deep Navy Grid', description: 'Signature DuelArena dark navy grid.', category: CosmeticCategory.BOARD_DESIGN, rarity: CosmeticRarity.COMMON, priceCoins: 0, isDefault: true, isPremiumOnly: false, previewConfigJson: { bg: '#0E1629', cell: '#141F38', border: '#243456' } },
    { slug: 'symbol-classic', name: 'Volt & Violet', description: 'Classic electric blue X and violet O markers.', category: CosmeticCategory.CUSTOM_SYMBOL, rarity: CosmeticRarity.COMMON, priceCoins: 0, isDefault: true, isPremiumOnly: false, previewConfigJson: { p1Color: '#3B82F6', p2Color: '#8B5CF6', style: 'classic' } },
    { slug: 'theme-midnight', name: 'Midnight Arena', description: 'Deep dark navy profile backdrop.', category: CosmeticCategory.PROFILE_THEME, rarity: CosmeticRarity.COMMON, priceCoins: 0, isDefault: true, isPremiumOnly: false, previewConfigJson: { accent: '#3B82F6', bg: '#0B1222' } },
    { slug: 'victory-pulse', name: 'Shockwave Pulse', description: 'Standard winning line pulse animation.', category: CosmeticCategory.VICTORY_ANIMATION, rarity: CosmeticRarity.COMMON, priceCoins: 0, isDefault: true, isPremiumOnly: false, previewConfigJson: { effect: 'pulse' } },

    // Coin-purchasable cosmetics
    { slug: 'frame-volt', name: 'Volt Circuit', description: 'Electric blue luminous avatar frame.', category: CosmeticCategory.AVATAR_FRAME, rarity: CosmeticRarity.RARE, priceCoins: 200, isDefault: false, isPremiumOnly: false, previewConfigJson: { borderColor: '#3B82F6', glow: true } },
    { slug: 'frame-amethyst', name: 'Amethyst Halo', description: 'Refined violet duel frame.', category: CosmeticCategory.AVATAR_FRAME, rarity: CosmeticRarity.EPIC, priceCoins: 450, isDefault: false, isPremiumOnly: false, previewConfigJson: { borderColor: '#8B5CF6', glow: true } },
    { slug: 'board-carbon', name: 'Carbon Tactical', description: 'Matte carbon cells with crisp cyan dividers.', category: CosmeticCategory.BOARD_DESIGN, rarity: CosmeticRarity.RARE, priceCoins: 300, isDefault: false, isPremiumOnly: false, previewConfigJson: { bg: '#090D16', cell: '#111827', border: '#1E3A5F' } },
    { slug: 'board-obsidian', name: 'Obsidian Vault', description: 'High-contrast obsidian slate grid.', category: CosmeticCategory.BOARD_DESIGN, rarity: CosmeticRarity.EPIC, priceCoins: 550, isDefault: false, isPremiumOnly: false, previewConfigJson: { bg: '#070910', cell: '#15192B', border: '#4C1D95' } },
    { slug: 'symbol-diamond', name: 'Prism & Ring', description: 'Geometric diamond and dual-ring pieces.', category: CosmeticCategory.CUSTOM_SYMBOL, rarity: CosmeticRarity.RARE, priceCoins: 250, isDefault: false, isPremiumOnly: false, previewConfigJson: { p1Color: '#38BDF8', p2Color: '#A78BFA', style: 'diamond' } },
    { slug: 'symbol-emerald', name: 'Emerald & Rose', description: 'Tournament high-contrast emerald and rose pieces.', category: CosmeticCategory.CUSTOM_SYMBOL, rarity: CosmeticRarity.EPIC, priceCoins: 400, isDefault: false, isPremiumOnly: false, previewConfigJson: { p1Color: '#10B981', p2Color: '#F43F5E', style: 'classic' } },
    { slug: 'theme-cobalt', name: 'Cobalt Command', description: 'Deep electric cobalt profile surface.', category: CosmeticCategory.PROFILE_THEME, rarity: CosmeticRarity.RARE, priceCoins: 200, isDefault: false, isPremiumOnly: false, previewConfigJson: { accent: '#60A5FA', bg: '#0A192F' } },
    { slug: 'victory-confetti', name: 'Spark Cascade', description: 'Crisp victory spark burst upon winning.', category: CosmeticCategory.VICTORY_ANIMATION, rarity: CosmeticRarity.RARE, priceCoins: 300, isDefault: false, isPremiumOnly: false, previewConfigJson: { effect: 'sparks' } },
    { slug: 'emote-gg', name: 'GG Wave', description: 'Animated Good Game reaction badge.', category: CosmeticCategory.EMOTE, rarity: CosmeticRarity.COMMON, priceCoins: 100, isDefault: false, isPremiumOnly: false, previewConfigJson: { label: 'GG', icon: 'handshake' } },
    { slug: 'emote-bolt', name: 'Clutch Move', description: 'Lightning reaction emote for bold plays.', category: CosmeticCategory.EMOTE, rarity: CosmeticRarity.RARE, priceCoins: 150, isDefault: false, isPremiumOnly: false, previewConfigJson: { label: 'Clutch!', icon: 'zap' } },

    // Premium-exclusive cosmetics (no competitive advantage)
    { slug: 'frame-apex-gold', name: 'Apex Crown Frame', description: 'Exclusive Arena Pass golden rim.', category: CosmeticCategory.AVATAR_FRAME, rarity: CosmeticRarity.LEGENDARY, priceCoins: 0, isDefault: false, isPremiumOnly: true, previewConfigJson: { borderColor: '#F59E0B', glow: true, crown: true } },
    { slug: 'board-royal-indigo', name: 'Royal Indigo Arena', description: 'Arena Pass exclusive indigo championship board.', category: CosmeticCategory.BOARD_DESIGN, rarity: CosmeticRarity.LEGENDARY, priceCoins: 0, isDefault: false, isPremiumOnly: true, previewConfigJson: { bg: '#0B0F26', cell: '#171E42', border: '#6366F1' } },
    { slug: 'victory-nova', name: 'Horizon Nova', description: 'Arena Pass exclusive victory wave.', category: CosmeticCategory.VICTORY_ANIMATION, rarity: CosmeticRarity.LEGENDARY, priceCoins: 0, isDefault: false, isPremiumOnly: true, previewConfigJson: { effect: 'nova' } },
  ];

  for (const item of cosmeticsData) {
    await prisma.cosmeticItem.upsert({
      where: { slug: item.slug },
      update: item,
      create: item,
    });
  }

  // 6. Local Dev Accounts (Admin + 2 Test Players)
  const adminEmail = process.env.SEED_ADMIN_EMAIL || 'admin@duelarena.local';
  const adminPass = process.env.SEED_ADMIN_PASSWORD || 'Admin@DuelArena2026!';
  const playerPass = process.env.SEED_PLAYER_PASSWORD || 'Player@DuelArena2026!';

  const seedUsers = [
    {
      email: adminEmail,
      password: adminPass,
      username: 'arena_admin',
      displayName: 'Arena Admin',
      playerId: 'DA-000001',
      role: UserRole.SUPER_ADMIN,
      isAdmin: true,
      rating: 1420,
      tier: RankTier.GOLD,
      wins: 18,
      losses: 6,
      draws: 2,
      coins: 1200,
    },
    {
      email: 'alice@duelarena.local',
      password: playerPass,
      username: 'nova_alice',
      displayName: 'Alice Vega',
      playerId: 'DA-100101',
      role: UserRole.USER,
      isAdmin: false,
      rating: 1265,
      tier: RankTier.SILVER,
      wins: 24,
      losses: 11,
      draws: 3,
      coins: 840,
    },
    {
      email: 'bob@duelarena.local',
      password: playerPass,
      username: 'cipher_bob',
      displayName: 'Bob Patel',
      playerId: 'DA-100102',
      role: UserRole.USER,
      isAdmin: false,
      rating: 1190,
      tier: RankTier.SILVER,
      wins: 19,
      losses: 14,
      draws: 2,
      coins: 650,
    },
  ];

  const defaultItems = await prisma.cosmeticItem.findMany({ where: { isDefault: true } });
  const createdUsers: Record<string, string> = {};

  for (const su of seedUsers) {
    const existing = await prisma.user.findUnique({ where: { email: su.email } });
    if (existing) {
      createdUsers[su.username] = existing.id;
      continue;
    }

    const passwordHash = await argon2.hash(su.password, ARGON2_OPTIONS);
    const totalMatches = su.wins + su.losses + su.draws;
    const user = await prisma.user.create({
      data: {
        email: su.email,
        emailVerified: true,
        passwordHash,
        role: su.role,
        birthYear: 1998,
        tutorialCompleted: true,
        profile: {
          create: {
            username: su.username,
            playerId: su.playerId,
            displayName: su.displayName,
            level: Math.max(1, Math.floor(totalMatches / 5) + 1),
            xp: totalMatches * 40,
            totalMatches,
            wins: su.wins,
            losses: su.losses,
            draws: su.draws,
            currentStreak: su.username === 'nova_alice' ? 3 : 1,
            bestStreak: su.username === 'nova_alice' ? 6 : 4,
          },
        },
        rewardBalance: {
          create: {
            balance: su.coins,
            totalEarned: su.coins,
            totalSpent: 0,
          },
        },
        rewardTransactions: {
          create: {
            type: 'REGISTRATION_BONUS',
            amount: 500,
            balanceAfter: 500,
            description: 'Welcome registration bonus',
            idempotencyKey: `seed-reg-${su.playerId}`,
          },
        },
        membership: {
          create: {
            plan: 'FREE',
            status: 'EXPIRED',
          },
        },
        ratings: {
          create: {
            gameId: gridDuel.id,
            seasonId: season.id,
            rating: su.rating,
            peakRating: su.rating + 30,
            tier: su.tier,
            matchesPlayed: totalMatches,
            wins: su.wins,
            losses: su.losses,
            draws: su.draws,
            weeklyRatingDelta: su.username === 'nova_alice' ? 65 : 22,
            monthlyRatingDelta: su.username === 'nova_alice' ? 140 : 88,
          },
        },
      },
    });

    createdUsers[su.username] = user.id;

    if (su.isAdmin) {
      await prisma.adminUser.upsert({
        where: { userId: user.id },
        update: {},
        create: {
          userId: user.id,
          adminRole: AdminRole.SUPER_ADMIN,
          permissionsJson: ['ALL'],
        },
      });
    }

    for (const item of defaultItems) {
      await prisma.userInventory.upsert({
        where: { userId_itemId: { userId: user.id, itemId: item.id } },
        update: {},
        create: { userId: user.id, itemId: item.id, source: 'DEFAULT' },
      });
    }
  }

  // Friend link between Alice and Bob
  const aliceId = createdUsers['nova_alice'];
  const bobId = createdUsers['cipher_bob'];
  if (aliceId && bobId) {
    await prisma.friend.upsert({
      where: { userId_friendId: { userId: aliceId, friendId: bobId } },
      update: {},
      create: { userId: aliceId, friendId: bobId },
    });
    await prisma.friend.upsert({
      where: { userId_friendId: { userId: bobId, friendId: aliceId } },
      update: {},
      create: { userId: bobId, friendId: aliceId },
    });
  }

  // 7. Free Tournaments
  const upcomingStart = new Date(Date.now() + 24 * 60 * 60 * 1000);
  await prisma.tournament.upsert({
    where: { slug: 'weekend-grid-cup' },
    update: {},
    create: {
      slug: 'weekend-grid-cup',
      gameId: gridDuel.id,
      title: 'Weekend Grid Cup',
      description: 'Free 8-player single-elimination Grid Duel bracket. Earn Arena Coins and bragging rights.',
      maxPlayers: 8,
      status: 'REGISTRATION',
      coinRewardFirst: 500,
      coinRewardSecond: 250,
      coinRewardParticipant: 50,
      startAt: upcomingStart,
    },
  });

  await prisma.tournament.upsert({
    where: { slug: 'rookie-tactics-open' },
    update: {},
    create: {
      slug: 'rookie-tactics-open',
      gameId: gridDuel.id,
      title: 'Rookie Tactics Open',
      description: 'Open free bracket welcoming newcomers and rising Bronze–Gold contenders.',
      maxPlayers: 16,
      status: 'UPCOMING',
      coinRewardFirst: 600,
      coinRewardSecond: 300,
      coinRewardParticipant: 50,
      startAt: new Date(Date.now() + 3 * 24 * 60 * 60 * 1000),
    },
  });

  // 8. Announcement
  const existingAnnouncement = await prisma.announcement.findFirst({ where: { title: 'Season 1: Ignition is Live' } });
  if (!existingAnnouncement) {
    await prisma.announcement.create({
      data: {
        title: 'Season 1: Ignition is Live',
        body: 'Climb from Bronze to Legend in Grid Duel. All standard gameplay, ranked matches, and tournaments are 100% free.',
        level: 'INFO',
        isActive: true,
      },
    });
  }

  console.log('DuelArena seed completed successfully.');
}

main()
  .catch((err) => {
    console.error('Seed failed:', err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
